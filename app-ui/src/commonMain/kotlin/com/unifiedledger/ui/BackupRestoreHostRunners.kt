package com.unifiedledger.ui

import com.unifiedledger.application.backup.BackupPreflightRejection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Off-thread backup-export run/land helper: executes [export] on [Dispatchers.Default], hops back
 * onto [scope]'s dispatcher, discards superseded generations, and converts unexpected throws into a
 * typed [BackupExportResult.Failed].
 */
internal fun runBackupExport(
    scope: CoroutineScope,
    generation: Generation,
    request: BackupExportRequest,
    export: (BackupExportRequest) -> BackupExportResult,
    isCurrentGeneration: (Generation) -> Boolean,
    land: (BackupExportResult) -> Unit,
) {
    scope.launch(Dispatchers.Default) {
        val result =
            try {
                export(request)
            } catch (_: Throwable) {
                BackupExportResult.Failed(BackupExportFailure.CONTAINER_WRITE_FAILED)
            }
        scope.launch {
            if (!isCurrentGeneration(generation)) return@launch
            land(result)
        }
    }
}

/**
 * Off-thread restore-preflight run/land helper: executes [preflight] on [Dispatchers.Default], hops
 * back onto [scope]'s dispatcher, discards superseded generations, and maps unexpected throws to
 * [BackupPreflightRejection.P706_SOURCE_READ_FAILED].
 */
internal fun runRestorePreflight(
    scope: CoroutineScope,
    generation: Generation,
    request: RestorePreflightRequest,
    preflight: (RestorePreflightRequest) -> RestorePreflightResult,
    isCurrentGeneration: (Generation) -> Boolean,
    land: (RestorePreflightResult) -> Unit,
) {
    scope.launch(Dispatchers.Default) {
        val result =
            try {
                preflight(request)
            } catch (_: Throwable) {
                RestorePreflightResult.Rejected(BackupPreflightRejection.P706_SOURCE_READ_FAILED)
            }
        scope.launch {
            if (!isCurrentGeneration(generation)) return@launch
            land(result)
        }
    }
}

/**
 * Off-thread restore-confirm run/land helper: executes [confirm] on [Dispatchers.Default], hops
 * back onto [scope]'s dispatcher, and guards landing against the result's post-switch generation
 * (delivering unguarded when [BackupRestoreSwitchResult.landingGeneration] is null).
 */
internal fun runRestoreConfirm(
    scope: CoroutineScope,
    token: RestorePreflightToken,
    confirm: suspend (RestorePreflightToken) -> BackupRestoreSwitchResult,
    isCurrentGeneration: (Generation) -> Boolean,
    land: (BackupRestoreSwitchResult) -> Unit,
) {
    scope.launch(Dispatchers.Default) {
        val result = confirm(token)
        scope.launch {
            val resultGeneration = result.landingGeneration
            if (resultGeneration != null && !isCurrentGeneration(resultGeneration)) return@launch
            land(result)
        }
    }
}
