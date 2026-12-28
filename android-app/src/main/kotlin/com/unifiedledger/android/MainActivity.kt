package com.unifiedledger.android

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.TransactionVoidRequestSnapshot
import com.unifiedledger.application.UuidV7Generator
import com.unifiedledger.application.UuidV7P801ReconciliationIdSource
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionVoidFactKind
import com.unifiedledger.domain.VoidReason
import com.unifiedledger.ui.LocalAppearanceMode
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.P503StartupState
import com.unifiedledger.ui.PointerMissingRecoveryState
import com.unifiedledger.ui.PointerRecoveryCandidateVerdict
import com.unifiedledger.ui.isDarkAppearance
import com.unifiedledger.ui.shell.DarkBackupRestoreHost
import com.unifiedledger.ui.shell.DarkLedgerReadGateway
import com.unifiedledger.ui.shell.DarkLedgerShell
import com.unifiedledger.ui.shell.DarkPendingOperationsHost
import com.unifiedledger.ui.shell.DarkVoidRequestSnapshotProvider
import com.unifiedledger.ui.shell.LedgerLeaseCalendarGateway
import com.unifiedledger.ui.shell.LedgerLeaseDarkBackupRestoreGateway
import com.unifiedledger.ui.shell.LedgerLeaseDarkCatalogGateway
import com.unifiedledger.ui.shell.LedgerLeaseDarkEntryGateway
import com.unifiedledger.ui.shell.LedgerLeaseDarkImportGateway
import com.unifiedledger.ui.shell.LedgerLeaseDarkInsightsGateway
import com.unifiedledger.ui.shell.LedgerLeaseDarkLedgerReadGateway
import com.unifiedledger.ui.shell.LedgerLeaseDarkLendingGateway
import com.unifiedledger.ui.shell.LedgerLeaseDarkReadableExportGateway
import com.unifiedledger.ui.shell.LedgerLeaseDarkReconciliationGateway
import com.unifiedledger.ui.shell.LedgerLeaseDarkRecurringBillGateway
import com.unifiedledger.ui.shell.LedgerLeaseDarkTagMerchantGateway
import com.unifiedledger.ui.shell.LocalAccountCardImageStore
import com.unifiedledger.ui.shell.LocalCardTiltProvider
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.security.SecureRandom

class MainActivity : ComponentActivity() {
    private val shellResumeNonce = mutableStateOf(0)
    private val cardFaceImageStore: AndroidCardFaceImageStore by lazy {
        AndroidCardFaceImageStore(applicationContext)
    }
    private val cardTiltProvider: AndroidCardTiltProvider by lazy {
        AndroidCardTiltProvider(this)
    }
    private val shellForeground = mutableStateOf(true)
    private var clockChangeReceiverRegistered = false
    private val clockChangeReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(
                context: Context?,
                intent: Intent?,
            ) {
                when (intent?.action) {
                    Intent.ACTION_TIMEZONE_CHANGED,
                    Intent.ACTION_TIME_CHANGED,
                    -> shellResumeNonce.value += 1
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        // D-203 startup trace: the earliest application-code point of the cold-start path.
        StartupTrace.emit("entry.activityCreate")
        super.onCreate(savedInstanceState)
        // targetSdk 37 enforces edge-to-edge on Android 15+ with no opt-out; the system bar
        // appearance follows the resolved appearance mode inside the composition (D-128, D-134).
        // P7-09 09.A (spec sections 2.1/2.2): the cold-start share. The Intent that launched this
        // Activity is validated into a neutral request here (before the composition subscribes);
        // the channel buffers it and the host routes it once Ready. A non-share launch is a no-op.
        //
        // P1-B + B3 (spec sections 2.2/4): the receipt is resolved by the PROCESS-scoped intake, so
        // an Activity recreation (rotation / config change) re-reading the SAME launch Intent reuses
        // the SAME deliveryId and its repeated delivery is REFUSED by the idempotent intake (the same
        // share is never admitted twice). HONEST LIMIT: the reducer-side pending slot lives in a
        // composition `remember`, so a recreation DOES lose the previously admitted held slot — this
        // is the spec section 8 item 7 device-gated residual, NOT a "slot survives config change"
        // guarantee. To keep the loss NON-SILENT, a refused repeat whose retained source is still
        // present is re-held under its EXISTING deliveryId (below), so the share surfaces the same
        // format prompt / typed re-share rather than vanishing.
        //
        // P7-09 09.B (D-226; spec section 5): a launcher SHORTCUT cold start takes the same path —
        // its explicit action is recognized here, resolved by the same process-scoped intake and
        // delivered into the same channel, so the shortcut goes through the SAME navigation gate as a
        // share and can never bypass the startup door or the confirmation chain.
        handleInboundIntent(intent, coldLaunch = true, recreated = savedInstanceState != null)
        // P7-09 09.B (D-226; spec sections 5/5.1): publish the dynamic shortcuts at most once per
        // process (a re-composition / recreation re-run is a no-op). Publication touches no ledger
        // data and only describes generic routes; the device leg (launcher task stack, app upgrade,
        // TalkBack) is 09.D's, not claimed here.
        AppShortcuts.publishOnce(this)
        val holder = ledgerProcessHolderFor(this)
        setContent {
            val appearancePreferences = remember { AndroidAppearancePreferences(applicationContext) }
            val faceImageStore = cardFaceImageStore
            val tiltProvider = cardTiltProvider
            val appearanceMode = appearancePreferences.appearance()
            val darkTheme = isDarkAppearance(appearanceMode)
            DisposableEffect(darkTheme) {
                val barStyle =
                    if (darkTheme) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    }
                enableEdgeToEdge(
                    statusBarStyle = barStyle,
                    navigationBarStyle = barStyle,
                )
                onDispose {}
            }
            val importSafLauncher =
                rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    holder?.safSlot?.deliverOpenDocumentResult?.invoke(uri)
                }
            val backupSaveLauncher =
                rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
                    holder?.safSlot?.deliverCreateDocumentResult?.invoke(uri)
                }
            val templateSaveLauncher =
                rememberLauncherForActivityResult(
                    ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
                ) { uri ->
                    holder?.safSlot?.deliverTemplateCreateDocumentResult?.invoke(uri)
                }
            val readableExportSaveLauncher =
                rememberLauncherForActivityResult(
                    ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
                ) { uri ->
                    holder?.safSlot?.deliverReadableExportCreateDocumentResult?.invoke(uri)
                }
            val restoreSourceLauncher =
                rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    holder?.safSlot?.deliverRestoreSourceResult?.invoke(uri)
                }
            val cardFacePickerLauncher =
                rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
                    faceImageStore.deliverPickerResult(uri)
                }
            DisposableEffect(cardFacePickerLauncher, faceImageStore) {
                faceImageStore.attachPickerLauncher {
                    cardFacePickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                    )
                }
                onDispose { faceImageStore.detachPickerLauncher() }
            }
            DisposableEffect(
                holder,
                importSafLauncher,
                backupSaveLauncher,
                templateSaveLauncher,
                readableExportSaveLauncher,
                restoreSourceLauncher,
            ) {
                holder?.safSlot?.launchOpenDocument = importSafLauncher::launch
                holder?.safSlot?.launchCreateDocument = backupSaveLauncher::launch
                holder?.safSlot?.launchTemplateCreateDocument = templateSaveLauncher::launch
                holder?.safSlot?.launchReadableExportCreateDocument = readableExportSaveLauncher::launch
                holder?.safSlot?.launchRestoreSource = restoreSourceLauncher::launch
                onDispose {
                    // The launchers themselves are disposed with the composition; clearing the
                    // slot here would race a recreation that re-points them.
                }
            }
            LaunchedEffect(holder) {
                holder?.ensureStarted()
            }
            val controller = holder?.controller
            val ledger = controller?.ledger
            val startupView = darkStartupViewFor(controller?.state, ledgerReady = ledger != null)
            CompositionLocalProvider(
                LocalAppearancePreferences provides appearancePreferences,
                LocalAppearanceMode provides appearanceMode,
                LocalAccountCardImageStore provides faceImageStore,
                LocalCardTiltProvider provides tiltProvider,
            ) {
                if (controller != null && startupView == DarkStartupView.Shell && ledger != null) {
                    val activeLedger = ledger
                    val gateway =
                        remember(activeLedger) {
                            LedgerLeaseDarkEntryGateway(
                                leaseScope = activeLedger,
                                onWriteSuccess = { holder?.invalidateAllWidgets() },
                            )
                        }
                    val readGateway =
                        remember(activeLedger) {
                            val delegate =
                                LedgerLeaseDarkLedgerReadGateway(
                                    leaseScope = activeLedger,
                                    onWriteSuccess = { holder?.invalidateAllWidgets() },
                                )
                            DarkReadGatewayWithVoidSnapshot(
                                delegate = delegate,
                                // A null snapshot (ledger not ready) is rejected by the void controller
                                // before it sends an unresolvable request.
                                ledgerIdProvider = { runCatching { activeLedger.ledgerId }.getOrNull() },
                            )
                        }
                    val importGateway =
                        remember(activeLedger) {
                            LedgerLeaseDarkImportGateway(
                                leaseScope = activeLedger,
                                onWriteSuccess = { holder?.invalidateAllWidgets() },
                            )
                        }
                    val readableExportGateway =
                        remember(activeLedger) {
                            LedgerLeaseDarkReadableExportGateway(leaseScope = activeLedger)
                        }
                    val backupRestoreGateway =
                        remember(activeLedger) {
                            LedgerLeaseDarkBackupRestoreGateway(
                                leaseScope = activeLedger,
                                onRestoreCommitted = { holder?.invalidateAllWidgets() },
                            )
                        }
                    val catalogGateway =
                        remember(activeLedger) {
                            LedgerLeaseDarkCatalogGateway(
                                leaseScope = activeLedger,
                                onWriteSuccess = { holder?.invalidateAllWidgets() },
                            )
                        }
                    val insightsGateway =
                        remember(activeLedger) {
                            LedgerLeaseDarkInsightsGateway(
                                leaseScope = activeLedger,
                                onWriteSuccess = { holder?.invalidateAllWidgets() },
                            )
                        }
                    val calendarGateway =
                        remember(activeLedger) {
                            LedgerLeaseCalendarGateway(leaseScope = activeLedger)
                        }
                    val tagMerchantGateway =
                        remember(activeLedger) {
                            LedgerLeaseDarkTagMerchantGateway(
                                leaseScope = activeLedger,
                                onWriteSuccess = { holder?.invalidateAllWidgets() },
                            )
                        }
                    val lendingGateway =
                        remember(activeLedger) {
                            LedgerLeaseDarkLendingGateway(leaseScope = activeLedger)
                        }
                    val recurringBillGateway =
                        remember(activeLedger) {
                            LedgerLeaseDarkRecurringBillGateway(
                                leaseScope = activeLedger,
                                onWriteSuccess = { holder?.invalidateAllWidgets() },
                            )
                        }
                    val reconciliationRandom = remember { SecureRandom() }
                    val reconciliationGateway =
                        remember(activeLedger, reconciliationRandom) {
                            LedgerLeaseDarkReconciliationGateway(
                                leaseScope = activeLedger,
                                reconciliationIdSource =
                                    UuidV7P801ReconciliationIdSource(
                                        UuidV7Generator(
                                            randomBytes = { count -> ByteArray(count).also(reconciliationRandom::nextBytes) },
                                        ),
                                    ),
                            )
                        }
                    val restoreConfirmHost =
                        remember(holder) {
                            holder?.let(DarkRestoreConfirmHostRegistry::hostFor)
                        }
                    val pendingOperationsHost =
                        remember(holder) {
                            holder?.let(DarkPendingOperationsHostRegistry::hostFor)
                        }
                    DarkLedgerShell(
                        entryGateway = gateway,
                        readGateway = readGateway,
                        importGateway = importGateway,
                        readableExportGateway = readableExportGateway,
                        backupRestoreGateway = backupRestoreGateway,
                        onRestoreCommitted = {
                            holder?.let {
                                DarkRestoreConfirmHostRegistry.release(it)
                                DarkPendingOperationsHostRegistry.clear(it)
                            }
                        },
                        restoreConfirmHost = restoreConfirmHost,
                        pendingOperationsHost = pendingOperationsHost,
                        catalogGateway = catalogGateway,
                        // Bootstrap-only widget notification; catalog writes invalidate through
                        // LedgerLeaseDarkCatalogGateway.onWriteSuccess exactly once.
                        onCatalogChanged = { holder?.invalidateAllWidgets() },
                        insightsGateway = insightsGateway,
                        calendarGateway = calendarGateway,
                        reconciliationGateway = reconciliationGateway,
                        tagMerchantGateway = tagMerchantGateway,
                        recurringBillGateway = recurringBillGateway,
                        lendingGateway = lendingGateway,
                        externalNavigationChannel = holder?.externalNavigationChannel,
                        inboundHostToken = this@MainActivity,
                        backHandler = { enabled, back ->
                            BackHandler(enabled = enabled, onBack = back)
                        },
                        appResumeNonce = shellResumeNonce.value,
                        appForeground = shellForeground.value,
                        onExit = { finish() },
                    )
                } else {
                    DarkStartupGate(
                        view = startupView,
                        onRetry = { controller?.start() },
                        onExit = { finish() },
                        onAdoptPointer = { controller?.adoptPointerRecovery() },
                        onDiscardAndReUpgrade = { controller?.discardPointerRecoveryAndReUpgrade() },
                        darkTheme = darkTheme,
                    )
                }
            }
        }
    }

    /**
     * P7-09 09.0 (spec section 2.2): a hot share/shortcut receipt. `onNewIntent` MUST call
     * `setIntent()` so `getIntent()` returns the NEW Intent — otherwise a later reader (a
     * re-composition, an Activity recreation restoring state) would still see the original launch
     * Intent and could re-consume or misroute it (official `Activity` reference).
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // The official requirement: without this the Activity keeps reporting the ORIGINAL Intent.
        setIntent(intent)
        StartupTrace.emit("entry.onNewIntent")
        // A hot receipt is a NEW user share (spec section 4), so it mints a FRESH deliveryId; the
        // process-scoped intake keeps the cold-launch id untouched.
        handleInboundIntent(intent, coldLaunch = false, recreated = false)
    }

    /**
     * P7-09 09.A delivery order (spec section 2.2; ACC-D-SHARE-01): the channel hands a request only
     * to a RESUMED host, so this adapter must report its own lifecycle. Without it the process-scoped
     * channel keeps pointing at a previous instance whose composition is still alive, and a share
     * accepted on the create path renders nowhere (device evidence: `entry.inboundIntake
     * kind=OpenImport` with an empty screen; the previous instance shows the same request once it is
     * brought forward).
     */
    override fun onResume() {
        super.onResume()
        shellForeground.value = true
        shellResumeNonce.value += 1
        cardTiltProvider.setForeground(true)
        registerClockChangeReceiver()
        ledgerProcessHolderFor(this)?.externalNavigationChannel?.onHostResumed(this)
    }

    override fun onPause() {
        unregisterClockChangeReceiver()
        super.onPause()
        cardTiltProvider.setForeground(false)
        shellForeground.value = false
        ledgerProcessHolderFor(this)?.externalNavigationChannel?.onHostPaused(this)
    }

    private fun registerClockChangeReceiver() {
        if (clockChangeReceiverRegistered) return
        val filter =
            IntentFilter().apply {
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
                addAction(Intent.ACTION_TIME_CHANGED)
            }
        registerReceiver(clockChangeReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        clockChangeReceiverRegistered = true
    }

    private fun unregisterClockChangeReceiver() {
        if (!clockChangeReceiverRegistered) return
        unregisterReceiver(clockChangeReceiver)
        clockChangeReceiverRegistered = false
    }

    /**
     * Validates one received Intent into a neutral request and delivers it to the process-scoped
     * channel. Zero formal effect on any rejection (spec section 2.3): the validator only reads the
     * Intent's own extras and never opens a stream or queries the provider, so nothing is written
     * and nothing blocks the main thread (P2-5 fix: the readability probe is a non-opening permission
     * check, never an `openInputStream`). A rejection is NOT silent (ACC-D-SHARE-02): it is reported
     * with its typed vector so the user sees why the share was refused.
     *
     * [coldLaunch] selects the receipt kind: a cold-launch receipt mints its deliveryId once per
     * FRESH launch and reuses it only for a recreation of the SAME Intent (P1-B: an Activity
     * recreation must not re-consume), while a hot `onNewIntent` receipt mints a fresh id.
     *
     * [recreated] carries the `savedInstanceState != null` fact: a config recreation re-reads the
     * SAME launch Intent and must reuse its id, while a FRESH launch inside a live process is a
     * genuinely new user share and mints a new one (spec section 4).
     * Which path a given sender takes on this device is P709-A04's to pin; both are handled here.
     */
    private fun handleInboundIntent(
        intent: Intent?,
        coldLaunch: Boolean,
        recreated: Boolean,
    ) {
        if (intent == null) return
        val holder = ledgerProcessHolderFor(this) ?: return
        // P7-09 09.B (D-226; spec sections 2.1/5): a launcher shortcut Intent is recognized by its
        // explicit, checkable action (never `ACTION_MAIN`) and resolved to one neutral request by the
        // SAME process-scoped intake, then delivered into the SAME channel and navigation gate the
        // share path uses. It is checked BEFORE the share face because a shortcut carries no stream:
        // running the share validator over it would produce a meaningless typed rejection. An action
        // that is neither a recognized shortcut action nor a share falls through to the share face and
        // is typed exactly as before (`ACTION_MAIN` → non-entry, other → UNSUPPORTED_ACTION), so this
        // never widens the launch path.
        val shortcutAction = intent.action
        if (ShortcutNavigationAction.requestFor(shortcutAction) != null) {
            val shortcutRequest =
                if (coldLaunch) {
                    holder.inboundIntake.coldLaunchShortcutRequest(shortcutAction)
                } else {
                    holder.inboundIntake.hotShortcutRequest(shortcutAction)
                }
            if (shortcutRequest != null) {
                StartupTrace.emit("entry.inboundShortcut kind=${shortcutRequest::class.simpleName}")
                holder.externalNavigationChannel.deliver(shortcutRequest)
            }
            return
        }
        val snapshot =
            snapshotShareIntent(intent) { uri ->
                // The read grant check: a NON-opening permission probe. It must never open the
                // stream here — the bounded read happens later, off the UI thread, under the user's
                // explicit format choice (spec sections 2.3/2.4).
                shareUriReadGranted(
                    uri = uri,
                    checkPermission = { candidate ->
                        checkUriPermission(candidate, android.os.Process.myPid(), android.os.Process.myUid(), Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    },
                    permissionGranted = android.content.pm.PackageManager.PERMISSION_GRANTED,
                )
            }
        val request =
            if (coldLaunch) {
                holder.inboundIntake.coldLaunchRequest(snapshot, recreated = recreated)
            } else {
                holder.inboundIntake.hotReceiptRequest(snapshot)
            }
        if (request == null) {
            // P7-09 09.A fix round (B3; spec section 2.2 line 105 / section 4): a bare early return
            // here would silently drop an already-admitted share on a config recreation. When the
            // repeat read of the SAME cold-launch Intent is REFUSED (already consumed) AND its
            // retained source is still present, re-hold the request under its EXISTING deliveryId so
            // the share is non-silent (the format prompt / typed re-share surfaces again). The id is
            // NOT re-consumed (the receipt ledger is untouched) and the retained source is not
            // re-retained; zero formal effect. A genuine non-share launch or a share with no retained
            // source is a true no-op.
            if (coldLaunch) {
                val receipt = holder.inboundIntake.coldLaunchReceipt()
                if (receipt != null &&
                    holder.inboundIntake.isRefusedRepeat(receipt.deliveryId) &&
                    holder.shareImportRegistry.contains(receipt.deliveryId) &&
                    retainedShareUri(intent) != null
                ) {
                    StartupTrace.emit("entry.inboundIntake kind=reHeldRefusedRepeat")
                    holder.externalNavigationChannel.deliver(
                        com.unifiedledger.ui.ExternalNavigationRequest
                            .OpenImport(receipt.deliveryId),
                    )
                }
            }
            // ACC-D-SHARE-02 (spec section 2.3): a share the validation face REFUSED must not leave the
            // screen untouched — a silent no-op is indistinguishable from a broken app, and the frozen
            // contract forbids an external entry's result falling into `-> Unit`. The refusal travels as
            // its typed, display-safe vector to the process-scoped channel, which shows it on the RESUMED
            // host only. Zero formal effect: nothing was opened, read or written.
            //
            // No guard is needed to keep an ACCEPTED share out of this branch: an accepted repeat of the
            // same launch Intent returns null above and is re-held there, and for the callers that do
            // reach here the probe is a PURE re-validation of the same snapshot (it mints no id and
            // consumes no receipt), so it returns null exactly when the snapshot is acceptable.
            holder.inboundIntake.rejectionFor(snapshot)?.let { rejection ->
                StartupTrace.emit("entry.inboundRejected kind=${rejection.name}")
                holder.externalNavigationChannel.notifyShareRejection(rejection.toShareRejectionReason())
            }
            return
        }
        // P7-09 09.A closed loop (spec sections 2.3/4; D-225; invariant 2): the accepted share's
        // platform Uri is retained IN-PROCESS, keyed by the neutral deliveryId, so the later format
        // selection can read the SAME stream. It is NEVER persisted, NEVER written to disk/env and
        // takePersistableUriPermission is NEVER called (D-146); the composition root's
        // AndroidShareImportSourcePort takes (and thereby releases) it on read/abandon.
        if (request is com.unifiedledger.ui.ExternalNavigationRequest.OpenImport) {
            retainedShareUri(intent)?.let { uri -> holder.shareImportRegistry.retain(request.deliveryId, uri) }
        }
        StartupTrace.emit("entry.inboundIntake kind=${request::class.simpleName}")
        holder.externalNavigationChannel.deliver(request)
    }
}

/**
 * M-02: process-scoped restore-confirm host keyed by the process ledger holder (never an Activity
 * context). The confirm coroutine and its final result survive Activity recreation; a committed
 * restore clears the host's consumed outcome promptly while keeping the empty carrier reusable for
 * the next restore.
 */
private object DarkRestoreConfirmHostRegistry {
    private val hosts = java.util.concurrent.ConcurrentHashMap<Any, DarkBackupRestoreHost>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun hostFor(owner: Any): DarkBackupRestoreHost = hosts[owner] ?: DarkBackupRestoreHost(scope).also { hosts[owner] = it }

    fun release(owner: Any) {
        hosts[owner]?.clear()
    }
}

/**
 * B1-C / M5-B: process-scoped pending-operations host keyed by the process ledger holder (never an
 * Activity context). Every Activity composing the shell shares the same host, so unresolved Entry,
 * route-replacement, undo-authorization and reconciliation-confirm identities survive multi-Activity
 * handoff; a committed restore explicitly clears the pending state.
 */
internal object DarkPendingOperationsHostRegistry {
    private val hosts = java.util.concurrent.ConcurrentHashMap<Any, DarkPendingOperationsHost>()

    fun hostFor(owner: Any): DarkPendingOperationsHost {
        hosts[owner]?.let { return it }
        val created = DarkPendingOperationsHost()
        return hosts.putIfAbsent(owner, created) ?: created
    }

    fun clear(owner: Any) {
        hosts[owner]?.clear()
    }
}

private class DarkReadGatewayWithVoidSnapshot(
    private val delegate: LedgerLeaseDarkLedgerReadGateway,
    private val ledgerIdProvider: () -> LedgerId?,
) : DarkLedgerReadGateway by delegate,
    DarkVoidRequestSnapshotProvider {
    override val ledgerId: LedgerId?
        get() = ledgerIdProvider()

    override fun requestVoidSnapshot(
        transactionId: TransactionId,
        reason: VoidReason,
    ): TransactionVoidRequestSnapshot? =
        ledgerIdProvider()?.let { id ->
            TransactionVoidRequestSnapshot(
                ledgerId = id,
                transactionId = transactionId,
                factKind = TransactionVoidFactKind.VOID,
                reason = reason,
            )
        }

    /**
     * Pre-resolves the `RESTORE` snapshot through the same active-ledger provider as the void
     * snapshot, so a restore call lost after sending still retains a recheckable snapshot.
     */
    override fun requestRestoreSnapshot(
        transactionId: TransactionId,
        reason: VoidReason,
    ): TransactionVoidRequestSnapshot? =
        ledgerIdProvider()?.let { id ->
            TransactionVoidRequestSnapshot(
                ledgerId = id,
                transactionId = transactionId,
                factKind = TransactionVoidFactKind.RESTORE,
                reason = reason,
            )
        }
}

internal sealed interface DarkStartupView {
    data object Loading : DarkStartupView

    data object Shell : DarkStartupView

    data class StartupError(
        val title: String,
        val message: String,
        val showRetry: Boolean = true,
    ) : DarkStartupView

    data class PointerRecovery(
        val title: String,
        val message: String,
        val candidateLines: List<String>,
        val showAdopt: Boolean,
        val showDiscard: Boolean,
    ) : DarkStartupView
}

internal fun darkStartupViewFor(
    state: P503StartupState?,
    ledgerReady: Boolean,
): DarkStartupView =
    when (state) {
        null ->
            DarkStartupView.StartupError(
                title = "无法打开本地账本",
                message = "本地数据库不可用。请退出后重启应用。",
                showRetry = false,
            )
        P503StartupState.StartupError ->
            DarkStartupView.StartupError(
                title = "无法打开本地账本",
                message = "本地数据库不可用。请重试，或退出后重启应用。",
            )
        P503StartupState.Starting -> DarkStartupView.Loading
        P503StartupState.Ready -> if (ledgerReady) DarkStartupView.Shell else DarkStartupView.Loading
        is P503StartupState.PointerRecovery -> darkPointerRecoveryView(state.state)
    }

internal fun darkPointerRecoveryCandidateLines(state: PointerMissingRecoveryState): List<String> =
    state.candidates.map { candidate ->
        val verdict =
            when (candidate.verdict) {
                PointerRecoveryCandidateVerdict.Adoptable -> "可采纳"
                PointerRecoveryCandidateVerdict.WrongVersion -> "版本过旧（不可采纳，可废弃后重跑旧库升级）"
                PointerRecoveryCandidateVerdict.Unusable -> "无法验证"
            }
        "代目录 gen-${candidate.generation}：$verdict"
    }

private fun darkPointerRecoveryView(state: PointerMissingRecoveryState): DarkStartupView.PointerRecovery =
    DarkStartupView.PointerRecovery(
        title = "需要恢复账本指针",
        message =
            "缺少活动代指针，但磁盘上存在候选代目录。「采纳已验证目录」会启用通过校验的代目录；" +
                "「废弃并重新升级」仅在需要时重跑旧库升级。请选择恢复方式。",
        candidateLines = darkPointerRecoveryCandidateLines(state),
        showAdopt = state.adoptableGeneration != null,
        showDiscard = state.legacyUpgradeAvailable && state.adoptableGeneration == null,
    )

@Composable
private fun DarkStartupGate(
    view: DarkStartupView,
    onRetry: () -> Unit,
    onExit: () -> Unit,
    onAdoptPointer: () -> Unit,
    onDiscardAndReUpgrade: () -> Unit,
    darkTheme: Boolean,
) {
    if (view == DarkStartupView.Loading) {
        DarkStartupLoading(darkTheme = darkTheme)
        return
    }
    if (view == DarkStartupView.Shell) return
    DarkLedgerTheme(darkTheme = darkTheme) {
        val colors = DarkLedgerTheme.colors
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(colors.bg)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (view) {
                    DarkStartupView.Loading,
                    DarkStartupView.Shell,
                    -> Unit
                    is DarkStartupView.StartupError -> {
                        DarkStartupHeading(title = view.title, message = view.message)
                        if (view.showRetry) {
                            DarkStartupActionButton(text = "重试", primary = true, onClick = onRetry)
                        }
                        DarkStartupActionButton(text = "退出", primary = !view.showRetry, onClick = onExit)
                    }
                    is DarkStartupView.PointerRecovery -> {
                        DarkStartupHeading(title = view.title, message = view.message)
                        if (view.candidateLines.isNotEmpty()) {
                            DarkStartupCandidateCard(lines = view.candidateLines)
                        }
                        if (view.showAdopt) {
                            DarkStartupActionButton(
                                text = "采纳已验证目录",
                                primary = true,
                                onClick = onAdoptPointer,
                            )
                        }
                        if (view.showDiscard) {
                            DarkStartupActionButton(
                                text = "废弃并重新升级",
                                primary = true,
                                onClick = onDiscardAndReUpgrade,
                            )
                        }
                        DarkStartupActionButton(text = "重试", primary = !view.showAdopt && !view.showDiscard, onClick = onRetry)
                        DarkStartupActionButton(text = "退出", primary = false, onClick = onExit)
                    }
                }
            }
        }
    }
}

@Composable
private fun DarkStartupHeading(
    title: String,
    message: String,
) {
    val colors = DarkLedgerTheme.colors
    BasicText(
        text = title,
        style = DarkLedgerTheme.textStyles.titleLarge.copy(color = colors.ink),
    )
    BasicText(
        text = message,
        style = DarkLedgerTheme.textStyles.bodyMedium.copy(color = colors.ink2, textAlign = TextAlign.Center),
    )
}

@Composable
private fun DarkStartupCandidateCard(lines: List<String>) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line2, shape)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        lines.forEach { line ->
            BasicText(
                text = line,
                style = DarkLedgerTheme.textStyles.bodySmall.copy(color = colors.ink2),
            )
        }
    }
}

@Composable
private fun DarkStartupActionButton(
    text: String,
    primary: Boolean,
    onClick: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(46.dp)
                .clip(shape)
                .background(if (primary) colors.accent else colors.surface2)
                .border(1.dp, if (primary) colors.accent else colors.line2, shape)
                .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = text,
            style =
                DarkLedgerTheme.textStyles.labelLarge.copy(
                    color = if (primary) colors.accentOn else colors.accentText,
                ),
        )
    }
}

@Composable
private fun DarkStartupLoading(darkTheme: Boolean) {
    DarkLedgerTheme(darkTheme = darkTheme) {
        val colors = DarkLedgerTheme.colors
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(colors.bg)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .windowInsetsPadding(WindowInsets.navigationBars),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(
                text = "正在打开账本…",
                style = DarkLedgerTheme.textStyles.bodyMedium.copy(color = colors.muted),
            )
        }
    }
}
