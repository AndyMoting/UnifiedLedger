package com.unifiedledger.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.unifiedledger.application.backup.BackupPreflightRejection
import com.unifiedledger.ui.BackupCancellationSignal
import com.unifiedledger.ui.BackupExportFailure
import com.unifiedledger.ui.BackupExportResult
import com.unifiedledger.ui.BackupRestoreRecoveryCause
import com.unifiedledger.ui.BackupRestoreRuntimeOutcome
import com.unifiedledger.ui.BackupRestoreStaleReason
import com.unifiedledger.ui.BackupRestoreSwitchResult
import com.unifiedledger.ui.LedgerLeaseScope
import com.unifiedledger.ui.RestorePreflightResult
import com.unifiedledger.ui.RestorePreflightSummary
import com.unifiedledger.ui.RestorePreflightToken
import com.unifiedledger.ui.backupExportConfirmEnabled
import com.unifiedledger.ui.backupExportOutcomeIsError
import com.unifiedledger.ui.backupExportOutcomeText
import com.unifiedledger.ui.restorePreflightConfirmEnabled
import com.unifiedledger.ui.restorePreflightOutcomeIsError
import com.unifiedledger.ui.restorePreflightOutcomeText
import com.unifiedledger.ui.restorePreviewLines
import com.unifiedledger.ui.restoreRecoveryText
import com.unifiedledger.ui.restoreSwitchOutcomeIsError
import com.unifiedledger.ui.restoreSwitchOutcomeText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Platform-independent encrypted backup & restore seam consumed by the dark 「我的」 screen.
 *
 * Lease contract:
 * - [exportBackup] and [runRestorePreflight] delegate to use cases that acquire and release their
 *   own operation lease internally; callers never wrap them in `leaseScope.leased`.
 * - [confirmRestore] MUST NOT hold an operation lease, because `ConfirmBackupRestoreUseCase`
 *   calls `owner.quiesce()` and holding a lease would self-deadlock with `QuiesceBlocked`.
 */
interface DarkBackupRestoreGateway {
    val backupAvailable: Boolean

    val restoreAvailable: Boolean

    suspend fun exportBackup(
        password: String,
        cancelRequested: () -> Boolean = { false },
    ): BackupExportResult

    suspend fun runRestorePreflight(password: String): RestorePreflightResult

    suspend fun confirmRestore(token: RestorePreflightToken): BackupRestoreSwitchResult
}

class LedgerLeaseDarkBackupRestoreGateway(
    private val leaseScope: LedgerLeaseScope,
    private val onRestoreCommitted: () -> Unit = {},
) : DarkBackupRestoreGateway {
    override val backupAvailable: Boolean
        get() = leaseScope.surfaces.backupExport

    override val restoreAvailable: Boolean
        get() = leaseScope.surfaces.backupRestore

    override suspend fun exportBackup(
        password: String,
        cancelRequested: () -> Boolean,
    ): BackupExportResult {
        val useCase =
            leaseScope.backupExport
                ?: return BackupExportResult.Failed(BackupExportFailure.RUNTIME_NOT_READY)
        val launch =
            leaseScope.backupExportLaunch(password)
                ?: return BackupExportResult.Failed(BackupExportFailure.RUNTIME_NOT_READY)
        val result =
            withContext(Dispatchers.IO) {
                try {
                    useCase.export(
                        request = launch.request,
                        cancellation = BackupCancellationSignal { cancelRequested() },
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Throwable) {
                    BackupExportResult.Failed(BackupExportFailure.CONTAINER_WRITE_FAILED)
                }
            }
        return if (leaseScope.isCurrentGeneration(launch.generation)) {
            result
        } else {
            BackupExportResult.Failed(BackupExportFailure.RUNTIME_NOT_READY)
        }
    }

    override suspend fun runRestorePreflight(password: String): RestorePreflightResult {
        val wiring = leaseScope.restoreWiring ?: return RestorePreflightResult.RuntimeNotReady
        val launch = leaseScope.restorePreflightLaunch(password) ?: return RestorePreflightResult.RuntimeNotReady
        val result =
            withContext(Dispatchers.IO) {
                try {
                    wiring.preflight.preflight(launch.request)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Throwable) {
                    RestorePreflightResult.Rejected(BackupPreflightRejection.P706_SOURCE_READ_FAILED)
                }
            }
        return if (leaseScope.isCurrentGeneration(launch.generation)) {
            result
        } else {
            RestorePreflightResult.RuntimeNotReady
        }
    }

    override suspend fun confirmRestore(token: RestorePreflightToken): BackupRestoreSwitchResult {
        val confirm =
            leaseScope.restoreWiring?.confirm
                ?: return BackupRestoreSwitchResult.Stale(
                    reason = BackupRestoreStaleReason.GenerationSuperseded,
                    runtime = BackupRestoreRuntimeOutcome.RestoredReady,
                    runtimeGeneration = leaseScope.activeGenerationForLanding(),
                )
        // Deliberately NOT wrapped in leaseScope.leased: ConfirmBackupRestoreUseCase calls
        // owner.quiesce(), and holding an operation lease here would self-deadlock with QuiesceBlocked.
        val result =
            withContext(Dispatchers.IO) {
                confirm.confirm(token)
            }
        val landingGeneration = result.landingGeneration
        // Terminal/fail-closed outcomes (RecoveryRequired or FailClosed/NotRestored with no active
        // generation) have landingGeneration == null and MUST pass through unguarded so the UI can
        // surface recovery/failure guidance rather than silently discarding them.
        if (landingGeneration == null) {
            return result
        }
        if (!leaseScope.isCurrentGeneration(landingGeneration)) {
            return BackupRestoreSwitchResult.Stale(
                reason = BackupRestoreStaleReason.GenerationSuperseded,
                runtime = BackupRestoreRuntimeOutcome.RestoredReady,
                runtimeGeneration = leaseScope.activeGenerationForLanding(),
            )
        }
        if (result is BackupRestoreSwitchResult.Committed) {
            onRestoreCommitted()
        }
        return result
    }
}

/** Non-sensitive outcome of one restore confirm executed on the process-scoped host. */
internal sealed interface DarkRestoreConfirmHostOutcome {
    data class Completed(
        val result: BackupRestoreSwitchResult,
    ) : DarkRestoreConfirmHostOutcome

    data class Failed(
        val message: String,
    ) : DarkRestoreConfirmHostOutcome
}

internal const val DARK_RESTORE_CONFIRM_FAILED_MESSAGE: String = "恢复切换失败，请稍后重试并确认账本状态。"

/**
 * Process-scoped carrier for the single in-flight restore confirm and its final outcome. An
 * Activity recreation must not cancel the confirm or lose its result; it never persists a
 * password, backup payload or token in saved instance state.
 */
class DarkBackupRestoreHost(
    private val scope: CoroutineScope,
) {
    internal var confirmRunning by mutableStateOf(false)
        private set

    internal var confirmOutcome by mutableStateOf<DarkRestoreConfirmHostOutcome?>(null)
        private set

    /**
     * N-01: the terminal restore state outlives outcome consumption and page recreation. Only an
     * explicit rebuild of a valid runtime may reset it via [resetTerminalStateForRebuiltRuntime].
     */
    internal var terminalState by mutableStateOf<DarkRestoreTerminalState?>(null)
        private set

    internal fun startConfirm(
        token: RestorePreflightToken,
        confirm: suspend (RestorePreflightToken) -> BackupRestoreSwitchResult,
    ): Job? {
        if (confirmRunning || confirmOutcome != null || terminalState != null) return null
        confirmRunning = true
        return scope.launch {
            try {
                val result = confirm(token)
                darkRestoreTerminalStateFor(result)?.let { terminalState = it }
                confirmOutcome = DarkRestoreConfirmHostOutcome.Completed(result)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                confirmOutcome = DarkRestoreConfirmHostOutcome.Failed(DARK_RESTORE_CONFIRM_FAILED_MESSAGE)
            } finally {
                confirmRunning = false
            }
        }
    }

    internal fun consumeConfirmOutcome(): DarkRestoreConfirmHostOutcome? {
        val outcome = confirmOutcome
        confirmOutcome = null
        return outcome
    }

    fun clear() {
        confirmOutcome = null
    }

    /** N-01: internal reset for a future explicit rebuild of a valid runtime only. */
    internal fun resetTerminalStateForRebuiltRuntime() {
        terminalState = null
    }
}

/** Terminal restore states that must outrank any facade/availability check on the shell. */
internal sealed interface DarkRestoreTerminalState {
    data class RecoveryRequired(
        val cause: BackupRestoreRecoveryCause,
    ) : DarkRestoreTerminalState

    data object FailClosed : DarkRestoreTerminalState
}

internal fun darkRestoreTerminalStateFor(result: BackupRestoreSwitchResult?): DarkRestoreTerminalState? =
    when (result) {
        null -> null
        is BackupRestoreSwitchResult.RecoveryRequired -> DarkRestoreTerminalState.RecoveryRequired(result.cause)
        is BackupRestoreSwitchResult.Stale ->
            if (result.runtime == BackupRestoreRuntimeOutcome.FailClosed) DarkRestoreTerminalState.FailClosed else null
        is BackupRestoreSwitchResult.Postponed ->
            if (result.runtime == BackupRestoreRuntimeOutcome.FailClosed) DarkRestoreTerminalState.FailClosed else null
        is BackupRestoreSwitchResult.AbortedBeforePublish ->
            if (result.runtime == BackupRestoreRuntimeOutcome.FailClosed) DarkRestoreTerminalState.FailClosed else null
        is BackupRestoreSwitchResult.Committed,
        is BackupRestoreSwitchResult.RolledBack,
        -> null
    }

internal const val DARK_RESTORE_FAIL_CLOSED_MESSAGE: String =
    "恢复切换未能完成，当前账本服务已关闭；请完全退出并重新启动应用后再试。"

internal fun darkRestoreTerminalTitle(state: DarkRestoreTerminalState): String =
    when (state) {
        is DarkRestoreTerminalState.RecoveryRequired -> "账本需要恢复"
        DarkRestoreTerminalState.FailClosed -> "需要重启应用"
    }

internal fun darkRestoreTerminalMessage(state: DarkRestoreTerminalState): String =
    when (state) {
        is DarkRestoreTerminalState.RecoveryRequired -> restoreRecoveryText(state.cause)
        DarkRestoreTerminalState.FailClosed -> DARK_RESTORE_FAIL_CLOSED_MESSAGE
    }

internal fun darkEncodeRestoreTerminalState(state: DarkRestoreTerminalState?): String? =
    when (state) {
        null -> null
        is DarkRestoreTerminalState.RecoveryRequired -> "recovery:${state.cause.name}"
        DarkRestoreTerminalState.FailClosed -> "fail_closed"
    }

internal fun darkDecodeRestoreTerminalState(encoded: String?): DarkRestoreTerminalState? =
    when {
        encoded == null -> null
        encoded == "fail_closed" -> DarkRestoreTerminalState.FailClosed
        encoded.startsWith("recovery:") ->
            BackupRestoreRecoveryCause.entries
                .firstOrNull { it.name == encoded.removePrefix("recovery:") }
                ?.let { cause -> DarkRestoreTerminalState.RecoveryRequired(cause) }
        else -> null
    }

internal const val DARK_BACKUP_EXPORT_INTERRUPTED_NOTICE: String = "上次备份导出已中断，请重新开始导出"
internal const val DARK_RESTORE_PREFLIGHT_INTERRUPTED_NOTICE: String = "上次恢复校验已中断，请重新校验"
internal const val DARK_TEMPLATE_DOWNLOAD_INTERRUPTED_NOTICE: String = "上次获取导入模板已中断，请重新获取"

internal fun darkOperationInterruptedNotice(
    savedWasRunning: Boolean,
    running: Boolean,
    message: String,
): String? = if (savedWasRunning && !running) message else null

internal fun darkBackupExportInterruptedNotice(
    savedWasRunning: Boolean,
    running: Boolean,
): String? = darkOperationInterruptedNotice(savedWasRunning, running, DARK_BACKUP_EXPORT_INTERRUPTED_NOTICE)

internal fun darkRestorePreflightInterruptedNotice(
    savedWasRunning: Boolean,
    running: Boolean,
): String? = darkOperationInterruptedNotice(savedWasRunning, running, DARK_RESTORE_PREFLIGHT_INTERRUPTED_NOTICE)

internal fun darkTemplateDownloadInterruptedNotice(
    savedWasRunning: Boolean,
    running: Boolean,
): String? = darkOperationInterruptedNotice(savedWasRunning, running, DARK_TEMPLATE_DOWNLOAD_INTERRUPTED_NOTICE)

/** Presentation state for the dark 「备份与恢复」 panel. */
internal class DarkBackupRestoreController(
    private val gateway: DarkBackupRestoreGateway?,
    private val onRestoreCommitted: () -> Unit = {},
    private val onRestoreTerminal: (DarkRestoreTerminalState) -> Unit = {},
    private val host: DarkBackupRestoreHost? = null,
    private val restoreGuard: () -> String? = { null },
    private val onOperationRunningChange: (exportRunning: Boolean, preflightRunning: Boolean) -> Unit = { _, _ -> },
) {
    var exportPassword by mutableStateOf("")
        private set
    var exportRunning by mutableStateOf(false)
        private set
    var exportCancelRequested by mutableStateOf(false)
        private set
    var exportOutcome by mutableStateOf<BackupExportResult?>(null)
        private set

    var restorePassword by mutableStateOf("")
        private set
    var preflightRunning by mutableStateOf(false)
        private set
    private var localConfirmRunning by mutableStateOf(false)
    val confirmRunning: Boolean
        get() = host?.let { it.confirmRunning || it.confirmOutcome != null } ?: localConfirmRunning
    var preflightOutcome by mutableStateOf<RestorePreflightResult?>(null)
        private set
    var preview by mutableStateOf<RestorePreflightSummary?>(null)
        private set
    var token by mutableStateOf<RestorePreflightToken?>(null)
        private set
    var switchOutcome by mutableStateOf<BackupRestoreSwitchResult?>(null)
        private set
    var interruptionNotice by mutableStateOf<String?>(null)
        private set
    var guardMessage by mutableStateOf<String?>(null)
        private set
    var confirmFailureMessage by mutableStateOf<String?>(null)
        private set

    val backupAvailable: Boolean
        get() = gateway?.backupAvailable == true

    val restoreAvailable: Boolean
        get() = gateway?.restoreAvailable == true

    val isBusy: Boolean
        get() = exportRunning || preflightRunning || confirmRunning

    val restoreTerminal: DarkRestoreTerminalState?
        get() = darkRestoreTerminalStateFor(switchOutcome) ?: host?.terminalState

    val isTerminal: Boolean
        get() = restoreTerminal != null

    val exportConfirmEnabled: Boolean
        get() = backupAvailable && !isBusy && backupExportConfirmEnabled(exportPassword, exportRunning)

    val exportCancelEnabled: Boolean
        get() = exportRunning && !exportCancelRequested

    val exportOutcomeText: String?
        get() = backupExportOutcomeText(exportOutcome)

    val exportOutcomeIsError: Boolean
        get() = backupExportOutcomeIsError(exportOutcome)

    val preflightConfirmEnabled: Boolean
        get() =
            restoreAvailable &&
                !isTerminal &&
                restoreGuard() == null &&
                !exportRunning &&
                restorePreflightConfirmEnabled(restorePassword, preflightRunning, confirmRunning)

    val switchConfirmEnabled: Boolean
        get() =
            restoreAvailable &&
                !isTerminal &&
                restoreGuard() == null &&
                preview != null &&
                token != null &&
                !isBusy

    val preflightOutcomeText: String?
        get() = restorePreflightOutcomeText(preflightOutcome)

    val preflightOutcomeIsError: Boolean
        get() = restorePreflightOutcomeIsError(preflightOutcome)

    val switchOutcomeText: String?
        get() = confirmFailureMessage ?: restoreSwitchOutcomeText(switchOutcome)

    val switchOutcomeIsError: Boolean
        get() = confirmFailureMessage != null || restoreSwitchOutcomeIsError(switchOutcome)

    val previewLines: List<String>
        get() = preview?.let { restorePreviewLines(it) } ?: emptyList()

    fun updateExportPassword(value: String) {
        if (exportRunning) return
        exportPassword = value
    }

    fun updateRestorePassword(value: String) {
        if (preflightRunning || confirmRunning) return
        if (restorePassword != value) {
            restorePassword = value
            preview = null
            token = null
        }
    }

    fun requestCancelExport() {
        if (exportCancelEnabled) exportCancelRequested = true
    }

    fun noteInterruptedOperation(message: String) {
        interruptionNotice = message
    }

    fun startExport(scope: CoroutineScope): Job? {
        val active = gateway ?: return null
        if (!exportConfirmEnabled) return null
        val password = exportPassword
        exportRunning = true
        exportCancelRequested = false
        exportOutcome = null
        interruptionNotice = null
        onOperationRunningChange(exportRunning, preflightRunning)
        return scope.launch {
            try {
                val result = active.exportBackup(password) { exportCancelRequested }
                exportOutcome = result
                if (result is BackupExportResult.Succeeded) {
                    exportPassword = ""
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } finally {
                exportRunning = false
                exportCancelRequested = false
                onOperationRunningChange(exportRunning, preflightRunning)
            }
        }
    }

    fun startPreflight(scope: CoroutineScope): Job? {
        val active = gateway ?: return null
        val blocked = restoreGuard()
        if (blocked != null) {
            guardMessage = blocked
            return null
        }
        if (isTerminal || !preflightConfirmEnabled) return null
        val password = restorePassword
        preflightRunning = true
        preflightOutcome = null
        preview = null
        token = null
        switchOutcome = null
        guardMessage = null
        interruptionNotice = null
        onOperationRunningChange(exportRunning, preflightRunning)
        return scope.launch {
            try {
                val result = active.runRestorePreflight(password)
                preflightOutcome = result
                if (result is RestorePreflightResult.PreviewReady) {
                    preview = result.summary
                    token = result.token
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } finally {
                preflightRunning = false
                onOperationRunningChange(exportRunning, preflightRunning)
            }
        }
    }

    fun confirmRestore(scope: CoroutineScope): Job? {
        val active = gateway ?: return null
        val activeToken = token ?: return null
        val blocked = restoreGuard()
        if (blocked != null) {
            guardMessage = blocked
            return null
        }
        if (!switchConfirmEnabled) return null
        guardMessage = null
        confirmFailureMessage = null
        switchOutcome = null
        val activeHost = host
        if (activeHost != null) {
            return activeHost.startConfirm(activeToken) { active.confirmRestore(it) }
        }
        localConfirmRunning = true
        return scope.launch {
            try {
                val result = active.confirmRestore(activeToken)
                applyConfirmOutcome(DarkRestoreConfirmHostOutcome.Completed(result))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                applyConfirmOutcome(DarkRestoreConfirmHostOutcome.Failed(DARK_RESTORE_CONFIRM_FAILED_MESSAGE))
            } finally {
                localConfirmRunning = false
            }
        }
    }

    /** Applies a host outcome delivered while the confirm outlived this composition. */
    fun syncWithHost() {
        val activeHost = host ?: return
        val outcome = activeHost.consumeConfirmOutcome() ?: return
        applyConfirmOutcome(outcome)
    }

    private fun applyConfirmOutcome(outcome: DarkRestoreConfirmHostOutcome) {
        when (outcome) {
            is DarkRestoreConfirmHostOutcome.Failed -> {
                confirmFailureMessage = outcome.message
                switchOutcome = null
            }
            is DarkRestoreConfirmHostOutcome.Completed -> {
                val result = outcome.result
                switchOutcome = result
                confirmFailureMessage = null
                when (result) {
                    is BackupRestoreSwitchResult.Committed -> {
                        preview = null
                        token = null
                        restorePassword = ""
                        onRestoreCommitted()
                    }
                    is BackupRestoreSwitchResult.RecoveryRequired -> {
                        preview = null
                        token = null
                        restorePassword = ""
                        onRestoreTerminal(DarkRestoreTerminalState.RecoveryRequired(result.cause))
                    }
                    is BackupRestoreSwitchResult.RolledBack,
                    is BackupRestoreSwitchResult.Stale,
                    is BackupRestoreSwitchResult.Postponed,
                    is BackupRestoreSwitchResult.AbortedBeforePublish,
                    -> {
                        val terminal = darkRestoreTerminalStateFor(result)
                        if (terminal != null) {
                            preview = null
                            token = null
                            restorePassword = ""
                            onRestoreTerminal(terminal)
                        } else if (result is BackupRestoreSwitchResult.RolledBack || result is BackupRestoreSwitchResult.Stale) {
                            preview = null
                            token = null
                        }
                    }
                }
            }
        }
    }

    /**
     * m-04: clears passwords, preflight preview/token and non-terminal outcomes when the user
     * closes the sub-page. An in-flight host confirm and an already-triggered terminal state are
     * deliberately preserved.
     */
    fun clearOnClose() {
        exportPassword = ""
        restorePassword = ""
        preview = null
        token = null
        preflightOutcome = null
        exportOutcome = null
        exportCancelRequested = false
        guardMessage = null
        confirmFailureMessage = null
        interruptionNotice = null
        if (restoreTerminal == null) switchOutcome = null
    }

    /** True while an export, preflight, or restore switch is in flight, absorbing back. */
    fun goBack(): Boolean = isBusy || isTerminal
}
