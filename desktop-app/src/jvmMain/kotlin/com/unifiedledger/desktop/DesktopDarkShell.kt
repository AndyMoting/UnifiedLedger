package com.unifiedledger.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalWindowInfo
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
import com.unifiedledger.ui.LedgerLeaseScope
import com.unifiedledger.ui.P503StartupState
import com.unifiedledger.ui.PointerMissingRecoveryState
import com.unifiedledger.ui.PointerRecoveryCandidateVerdict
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
import com.unifiedledger.ui.theme.DarkLedgerTheme
import java.security.SecureRandom

/** The complete set of dark-shell gateways over one Desktop [LedgerLeaseScope]. */
internal class DesktopDarkShellGateways(
    val entryGateway: LedgerLeaseDarkEntryGateway,
    val readGateway: DarkLedgerReadGateway,
    val importGateway: LedgerLeaseDarkImportGateway,
    val readableExportGateway: LedgerLeaseDarkReadableExportGateway,
    val backupRestoreGateway: LedgerLeaseDarkBackupRestoreGateway,
    val catalogGateway: LedgerLeaseDarkCatalogGateway,
    val insightsGateway: LedgerLeaseDarkInsightsGateway,
    val calendarGateway: LedgerLeaseCalendarGateway,
    val tagMerchantGateway: LedgerLeaseDarkTagMerchantGateway,
    val recurringBillGateway: LedgerLeaseDarkRecurringBillGateway,
    val lendingGateway: LedgerLeaseDarkLendingGateway,
    val reconciliationGateway: LedgerLeaseDarkReconciliationGateway,
)

/**
 * Builds the Desktop dark-shell gateway set over the active lease scope, mirroring the Android
 * composition root. Every gateway routes business work through [LedgerLeaseScope] so the
 * operation lease is non-vacuous by construction. Desktop has no home-screen widgets, so the
 * write-success hooks stay no-ops by default.
 */
internal fun desktopDarkShellGateways(
    leaseScope: LedgerLeaseScope,
    onWriteSuccess: () -> Unit = {},
): DesktopDarkShellGateways {
    val entryGateway =
        LedgerLeaseDarkEntryGateway(
            leaseScope = leaseScope,
            onWriteSuccess = onWriteSuccess,
        )
    val readGateway =
        DesktopDarkReadGatewayWithVoidSnapshot(
            delegate =
                LedgerLeaseDarkLedgerReadGateway(
                    leaseScope = leaseScope,
                    onWriteSuccess = onWriteSuccess,
                ),
            ledgerIdProvider = { runCatching { leaseScope.ledgerId }.getOrNull() },
        )
    val reconciliationRandom = SecureRandom()
    return DesktopDarkShellGateways(
        entryGateway = entryGateway,
        readGateway = readGateway,
        importGateway =
            LedgerLeaseDarkImportGateway(
                leaseScope = leaseScope,
                onWriteSuccess = onWriteSuccess,
            ),
        readableExportGateway = LedgerLeaseDarkReadableExportGateway(leaseScope = leaseScope),
        backupRestoreGateway =
            LedgerLeaseDarkBackupRestoreGateway(
                leaseScope = leaseScope,
                onRestoreCommitted = onWriteSuccess,
            ),
        catalogGateway =
            LedgerLeaseDarkCatalogGateway(
                leaseScope = leaseScope,
                onWriteSuccess = onWriteSuccess,
            ),
        insightsGateway =
            LedgerLeaseDarkInsightsGateway(
                leaseScope = leaseScope,
                onWriteSuccess = onWriteSuccess,
            ),
        calendarGateway = LedgerLeaseCalendarGateway(leaseScope = leaseScope),
        tagMerchantGateway =
            LedgerLeaseDarkTagMerchantGateway(
                leaseScope = leaseScope,
                onWriteSuccess = onWriteSuccess,
            ),
        recurringBillGateway =
            LedgerLeaseDarkRecurringBillGateway(
                leaseScope = leaseScope,
                onWriteSuccess = onWriteSuccess,
            ),
        lendingGateway = LedgerLeaseDarkLendingGateway(leaseScope = leaseScope),
        reconciliationGateway =
            LedgerLeaseDarkReconciliationGateway(
                leaseScope = leaseScope,
                reconciliationIdSource =
                    UuidV7P801ReconciliationIdSource(
                        UuidV7Generator(
                            randomBytes = { count -> ByteArray(count).also(reconciliationRandom::nextBytes) },
                        ),
                    ),
            ),
    )
}

/**
 * Adds the pre-dispatch void/restore snapshots to the lease-scoped read gateway, exactly like
 * the Android host adapter. A null ledger id is rejected by the controllers before they send
 * an unresolvable request.
 */
private class DesktopDarkReadGatewayWithVoidSnapshot(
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

    /** Pre-resolves the `RESTORE` snapshot through the same active-ledger provider. */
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

/**
 * The Desktop mount of the shared dark shell. Hosts live for the window composition; a
 * committed restore clears both (mirroring the Android process-scoped registries).
 */
@Composable
internal fun DesktopDarkLedgerShell(
    leaseScope: LedgerLeaseScope,
    onExit: () -> Unit,
    backHandler: @Composable (enabled: Boolean, onBack: () -> Unit) -> Unit,
    // Testable host hook: bumping this nonce restarts the Calendar ambient boundary effect and
    // recomputes the device-timezone scene immediately (desktop has no broadcast clock signal).
    clockChangeNonce: Int = 0,
) {
    val compositionScope = rememberCoroutineScope()
    val restoreConfirmHost = remember { DarkBackupRestoreHost(compositionScope) }
    val pendingOperationsHost = remember { DarkPendingOperationsHost() }
    val gateways = remember(leaseScope) { desktopDarkShellGateways(leaseScope) }
    val appForeground = LocalWindowInfo.current.isWindowFocused
    DarkLedgerShell(
        entryGateway = gateways.entryGateway,
        readGateway = gateways.readGateway,
        importGateway = gateways.importGateway,
        readableExportGateway = gateways.readableExportGateway,
        backupRestoreGateway = gateways.backupRestoreGateway,
        onRestoreCommitted = {
            restoreConfirmHost.clear()
            pendingOperationsHost.clear()
        },
        restoreConfirmHost = restoreConfirmHost,
        pendingOperationsHost = pendingOperationsHost,
        catalogGateway = gateways.catalogGateway,
        insightsGateway = gateways.insightsGateway,
        calendarGateway = gateways.calendarGateway,
        reconciliationGateway = gateways.reconciliationGateway,
        tagMerchantGateway = gateways.tagMerchantGateway,
        recurringBillGateway = gateways.recurringBillGateway,
        lendingGateway = gateways.lendingGateway,
        backHandler = backHandler,
        appForeground = appForeground,
        clockChangeNonce = clockChangeNonce,
        onExit = onExit,
    )
}

/**
 * The Desktop startup / pointer-recovery gate rendered before the shell is Ready. Mirrors the
 * Android startup faces' decisions: Retry/Exit only on StartupError, and the verified-candidate
 * adoption (plus the legacy discard branch only when the platform really offers one) on
 * PointerRecovery.
 */
@Composable
internal fun DesktopDarkStartupGate(
    state: P503StartupState,
    onRetry: () -> Unit,
    onExit: () -> Unit,
    onAdoptPointer: () -> Unit,
    onDiscardAndReUpgrade: () -> Unit,
    darkTheme: Boolean,
) {
    if (state == P503StartupState.Ready) return
    DarkLedgerTheme(darkTheme = darkTheme) {
        val colors = DarkLedgerTheme.colors
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(colors.bg)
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
                when (state) {
                    P503StartupState.Starting ->
                        BasicText(
                            text = "正在打开本地账本…",
                            style = DarkLedgerTheme.textStyles.bodyMedium.copy(color = colors.muted),
                        )
                    P503StartupState.Ready -> Unit
                    P503StartupState.StartupError -> {
                        DesktopStartupHeading(
                            title = "无法打开本地账本",
                            message = "本地数据库不可用。请重试，或退出后重启应用。",
                        )
                        DesktopStartupActionButton(text = "重试", primary = true, onClick = onRetry)
                        DesktopStartupActionButton(text = "退出", primary = false, onClick = onExit)
                    }
                    is P503StartupState.PointerRecovery -> {
                        val recovery = state.state
                        DesktopStartupHeading(
                            title = "需要恢复账本指针",
                            message =
                                "缺少活动代指针，但磁盘上存在候选代目录。「采纳已验证目录」会启用通过校验的代目录；" +
                                    "「废弃并重新升级」仅在需要时重跑旧库升级。请选择恢复方式。",
                        )
                        val candidateLines = desktopPointerRecoveryCandidateLines(recovery)
                        if (candidateLines.isNotEmpty()) {
                            DesktopStartupCandidateCard(lines = candidateLines)
                        }
                        if (recovery.adoptableGeneration != null) {
                            DesktopStartupActionButton(
                                text = "采纳已验证目录",
                                primary = true,
                                onClick = onAdoptPointer,
                            )
                        }
                        if (recovery.legacyUpgradeAvailable && recovery.adoptableGeneration == null) {
                            DesktopStartupActionButton(
                                text = "废弃并重新升级",
                                primary = true,
                                onClick = onDiscardAndReUpgrade,
                            )
                        }
                        DesktopStartupActionButton(
                            text = "重试",
                            primary = recovery.adoptableGeneration == null && !recovery.legacyUpgradeAvailable,
                            onClick = onRetry,
                        )
                        DesktopStartupActionButton(text = "退出", primary = false, onClick = onExit)
                    }
                }
            }
        }
    }
}

private fun desktopPointerRecoveryCandidateLines(state: PointerMissingRecoveryState): List<String> =
    state.candidates.map { candidate ->
        val verdict =
            when (candidate.verdict) {
                PointerRecoveryCandidateVerdict.Adoptable -> "可采纳"
                PointerRecoveryCandidateVerdict.WrongVersion -> "版本过旧（不可采纳，可废弃后重跑旧库升级）"
                PointerRecoveryCandidateVerdict.Unusable -> "无法验证"
            }
        "代目录 gen-${candidate.generation}：$verdict"
    }

@Composable
private fun DesktopStartupHeading(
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
private fun DesktopStartupCandidateCard(lines: List<String>) {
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
private fun DesktopStartupActionButton(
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
