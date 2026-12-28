package com.unifiedledger.ui.shell

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.SuggestionPrefillCandidate
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CounterpartyId
import com.unifiedledger.domain.TransactionId
import kotlinx.coroutines.launch

@Composable
fun DarkQuickEntrySheet(
    gateway: DarkEntryGateway?,
    onDismiss: () -> Unit,
    onSaved: () -> Unit = {},
    modifier: Modifier = Modifier,
    reloadKey: Int = 0,
    initialType: DarkEntryKind = DarkEntryKind.EXPENSE,
    initialKind: DarkEntryKind = initialType,
    navigationRequestKey: Int = 0,
    onActivityChange: (DarkQuickEntryActivityState) -> Unit = {},
    prefillOriginalTransactionId: TransactionId? = null,
    prefillCounterpartyId: CounterpartyId? = null,
    prefillAccountId: AccountId? = null,
    prefill: DarkQuickEntryPrefill? = null,
    prefillSuggestion: SuggestionPrefillCandidate? = null,
    frozenSnapshotStore: DarkEntryFrozenSnapshotStore? = null,
    ledgerGenerationKey: String = "",
    onBusyChanged: ((Boolean) -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val statusBarTop = with(LocalDensity.current) { WindowInsets.statusBars.getTop(this).toDp() }
    val creatingCounterpartyState = remember { mutableStateOf(false) }
    var savedFrozenSnapshot by rememberSaveable(ledgerGenerationKey, stateSaver = DARK_FROZEN_SNAPSHOT_SAVER) {
        mutableStateOf<DarkEntryFrozenSnapshot?>(null)
    }
    val controller =
        remember(gateway, prefillOriginalTransactionId, prefillCounterpartyId, prefillAccountId, prefillSuggestion, frozenSnapshotStore, ledgerGenerationKey) {
            gateway?.let {
                DarkEntryController(
                    gateway = it,
                    prefillOriginalTransactionId = prefillOriginalTransactionId,
                    prefillCounterpartyId = prefillCounterpartyId,
                    prefillAccountId = prefillAccountId,
                    initialFrozenSnapshot = savedFrozenSnapshot,
                    frozenSnapshotStore = frozenSnapshotStore,
                    onFrozenSnapshotChanged = { snapshot -> savedFrozenSnapshot = snapshot },
                    ledgerGenerationKey = ledgerGenerationKey,
                    onBusyChanged = { busy ->
                        onBusyChanged?.invoke(busy || creatingCounterpartyState.value)
                    },
                )
            }
        }
    LaunchedEffect(controller, reloadKey) {
        if (controller != null) {
            if (reloadKey == 0) controller.load() else controller.reload()
        }
    }
    val canDismiss = controller?.canDismiss ?: true
    QuietGlassSheetScaffold(
        modifier = modifier,
        topBar = {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.statusBars),
            ) {
                DarkQuickEntryTopBar(
                    onDismiss = { if (canDismiss) onDismiss() },
                    canDismiss = canDismiss,
                )
            }
        },
        body = {
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(top = statusBarTop + QUICK_ENTRY_TOP_BAR_HEIGHT),
            ) {
                if (controller != null && controller.hasUnknownCommit) {
                    // Rendered outside the options branch so frozen recovery (recheck) stays reachable
                    // even while options are loading or failed to load.
                    DarkUnknownCommitBanner(
                        message = controller.unknownCommitMessage ?: UNKNOWN_COMMIT_MESSAGE,
                        recheckMessage = controller.recheckMessage,
                        canRecheck = controller.frozenUnknown != null,
                        rechecking = controller.rechecking,
                        onRecheck = {
                            scope.launch {
                                val outcome = controller.recheckUnknown()
                                if (outcome == DarkEntryRecheckOutcome.Confirmed) onSaved()
                            }
                        },
                        onDismiss = { controller.dismissUnknownCommit() },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                }
                if (gateway == null || controller == null) {
                    DarkSheetMessage(
                        text = NOT_READY_MESSAGE,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    )
                } else {
                    val options = controller.options
                    if (options == null && controller.loading) {
                        DarkSheetMessage(
                            text = "正在读取账户和分类…",
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                        )
                    } else if (options == null) {
                        DarkEntryLoadError(
                            message = controller.loadError ?: "暂时读不到账户和分类，请稍后再试",
                            onRetry = { scope.launch { controller.load() } },
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                        )
                    } else {
                        key(navigationRequestKey, darkQuickEntryPrefillStableKey(prefill)) {
                            DarkQuickEntryContent(
                                controller = controller,
                                options = options,
                                onSaved = onSaved,
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                initialKind = initialKind,
                                prefillSuggestion = prefillSuggestion,
                                onActivityChange = onActivityChange,
                                onBusyChanged = onBusyChanged,
                                creatingCounterpartyState = creatingCounterpartyState,
                                gateway = gateway,
                                prefill = prefill,
                            )
                        }
                    }
                }
            }
        },
    )
}
