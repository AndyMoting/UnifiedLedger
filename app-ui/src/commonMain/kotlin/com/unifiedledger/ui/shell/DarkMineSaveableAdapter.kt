package com.unifiedledger.ui.shell

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import com.unifiedledger.application.ImportFormatId
import com.unifiedledger.domain.AccountId
import kotlinx.datetime.YearMonth

internal fun darkMineSavedStateToSaveable(state: DarkMineSavedState): List<String> =
    listOf(
        state.step.name,
        state.activeSessionInputRef.orEmpty(),
        state.activeSessionFormatId.orEmpty(),
        state.unlinkedDefaultAccountId?.value.orEmpty(),
        state.filterUnbooked.toString(),
        state.filterUnlinkedAccounts.toString(),
        state.filterUnselected.toString(),
        state.filterOnlyExpenseAndIncome.toString(),
        state.selectedFormatId?.value.orEmpty(),
        darkEncodeUnknownRequests(state.unknownRequests),
        darkEncodeUnknownRouteRequests(state.unknownRouteRequests),
        state.batchUnknownItem?.let(::darkEncodeBatchItem).orEmpty(),
        state.batchConfirmedAt.orEmpty(),
        darkEncodeDirtyDrafts(state.dirtyDrafts),
        darkEncodeSelectionOverrides(state.localSelectionOverrides),
    )

internal fun darkMineSavedStateFromSaveable(values: List<String>): DarkMineSavedState {
    fun value(index: Int): String = values.getOrNull(index).orEmpty()
    return DarkMineSavedState(
        step = DarkMineStep.entries.firstOrNull { it.name == value(0) } ?: DarkMineStep.ENTRY,
        activeSessionInputRef = value(1).takeIf { it.isNotBlank() },
        activeSessionFormatId = value(2).takeIf { it.isNotBlank() },
        unlinkedDefaultAccountId = value(3).takeIf { it.isNotBlank() }?.let(::AccountId),
        filterUnbooked = value(4).toBooleanStrictOrNull() ?: false,
        filterUnlinkedAccounts = value(5).toBooleanStrictOrNull() ?: false,
        filterUnselected = value(6).toBooleanStrictOrNull() ?: false,
        filterOnlyExpenseAndIncome = if (values.size > 7) value(7).toBooleanStrictOrNull() ?: true else true,
        selectedFormatId = value(8).takeIf { it.isNotBlank() }?.let(::ImportFormatId),
        unknownRequests = if (values.size > 9) darkDecodeUnknownRequests(value(9)) else emptyMap(),
        unknownRouteRequests = if (values.size > 10) darkDecodeUnknownRouteRequests(value(10)) else emptyMap(),
        batchUnknownItem = if (values.size > 11) darkDecodeBatchItem(value(11)) else null,
        batchConfirmedAt = value(12).takeIf { it.isNotBlank() },
        dirtyDrafts = if (values.size > 13) darkDecodeDirtyDrafts(value(13)) else emptyMap(),
        localSelectionOverrides = if (values.size > 14) darkDecodeSelectionOverrides(value(14)) else emptyMap(),
    )
}

internal fun darkMineUnknownStateToSaveable(state: DarkMineUnknownState): List<String> =
    listOf(
        darkEncodeUnknownRequests(state.unknownRequests),
        darkEncodeUnknownRouteRequests(state.unknownRouteRequests),
        state.batchUnknownItem?.let(::darkEncodeBatchItem).orEmpty(),
        state.batchConfirmedAt.orEmpty(),
    )

internal fun darkMineUnknownStateFromSaveable(values: List<String>): DarkMineUnknownState {
    fun value(index: Int): String = values.getOrNull(index).orEmpty()
    return DarkMineUnknownState(
        unknownRequests = darkDecodeUnknownRequests(value(0)),
        unknownRouteRequests = darkDecodeUnknownRouteRequests(value(1)),
        batchUnknownItem = darkDecodeBatchItem(value(2)),
        batchConfirmedAt = value(3).takeIf { it.isNotBlank() },
    )
}

internal fun darkMineControllerSaver(
    gateway: DarkImportGateway?,
    readGateway: DarkLedgerReadGateway?,
    onCatalogChanged: () -> Unit,
    onConfirmSuccess: (YearMonth?) -> Unit,
    onCatalogBootstrapChanged: () -> Unit = onCatalogChanged,
): Saver<DarkMineController, Any> =
    listSaver(
        save = { controller -> darkMineSavedStateToSaveable(controller.snapshotForSave()) },
        restore = { values ->
            DarkMineController(gateway, readGateway, onCatalogChanged, onCatalogBootstrapChanged, onConfirmSuccess).apply {
                applySavedState(darkMineSavedStateFromSaveable(values))
            }
        },
    )
