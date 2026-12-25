package com.unifiedledger.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue
import com.unifiedledger.application.ExplicitManualSave
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRequestIdentity
import com.unifiedledger.application.ImportRouteReplacementPreview
import com.unifiedledger.application.ImportRouteReplacementPreviewDirection
import com.unifiedledger.application.ImportRouteReplacementPreviewLeg
import com.unifiedledger.application.ImportRouteReplacementPreviewLegRole
import com.unifiedledger.application.ImportRouteReplacementPreviewOffer
import com.unifiedledger.application.ImportRouteReplacementRequest
import com.unifiedledger.application.ImportRouteReplacementTarget
import com.unifiedledger.application.ImportSessionDetail
import com.unifiedledger.application.ImportSessionItemDisposition
import com.unifiedledger.application.ImportSessionItemProvenance
import com.unifiedledger.application.ImportSessionItemRecord
import com.unifiedledger.application.ImportSessionRecovery
import com.unifiedledger.application.ImportSessionUndoBlock
import com.unifiedledger.application.ImportSessionUndoBlockKind
import com.unifiedledger.application.ImportSessionUndoMember
import com.unifiedledger.application.ImportSessionUndoPreviewResult
import com.unifiedledger.application.ImportSessionUndoRequest
import com.unifiedledger.application.ImportSessionUnprovenRow
import com.unifiedledger.application.PaymentAccountOption
import com.unifiedledger.application.RequestId
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.domain.TransactionVersionId

/*
 * Wiring glue for Features #3 / #4 / #6 that must stay out of the already-large DarkLedgerShell
 * body: the transient overlay/prefill holder and the pure detail-action visibility decisions.
 */

/** Shell-scoped state that resets whenever `ledgerGenerationKey` increments. */
internal class DarkShellRemaining6State {
    var annotationEditTransactionId by mutableStateOf<String?>(null)
    var routeReplacementTransactionId by mutableStateOf<String?>(null)
    var showLendingPositions by mutableStateOf(false)
    var quickEntryPrefillOriginalTransactionId by mutableStateOf<String?>(null)
    var quickEntryPrefillCounterpartyId by mutableStateOf<String?>(null)

    fun clearTransientOverlays() {
        annotationEditTransactionId = null
        routeReplacementTransactionId = null
        showLendingPositions = false
    }

    fun clearQuickEntryPrefill() {
        quickEntryPrefillOriginalTransactionId = null
        quickEntryPrefillCounterpartyId = null
    }

    fun prepareQuickEntry(
        originalTransactionId: String?,
        counterpartyId: String?,
    ) {
        clearTransientOverlays()
        quickEntryPrefillOriginalTransactionId = originalTransactionId
        quickEntryPrefillCounterpartyId = counterpartyId
    }
}

/** Refund action is offered only for a non-voided ordinary expense and a wired refund entry. */
internal fun darkDetailRefundActionVisible(
    detail: DarkTransactionDetailData,
    entryRefundAvailable: Boolean,
): Boolean = entryRefundAvailable && !detail.isVoided && detail.kind == TransactionKind.EXPENSE

/** Annotation edit action is offered only when the annotation write surface is wired. */
internal fun darkDetailAnnotationActionVisible(
    detail: DarkTransactionDetailData,
    annotationAvailable: Boolean,
): Boolean = annotationAvailable && !detail.isVoided

/** Route-replacement action is offered only after the detail's own preview answered Available. */
internal fun darkDetailRouteReplacementActionVisible(
    detail: DarkTransactionDetailData,
    routeReplacementPreviewAvailable: Boolean,
): Boolean = routeReplacementPreviewAvailable && !detail.isVoided

/** Shared mutual-exclusion gate for detail quick actions while an edit/void is active or unresolved. */
internal fun darkDetailActionsEnabled(
    anySubmitting: Boolean,
    voidUnresolved: Boolean,
    editUnresolved: Boolean,
): Boolean = !anySubmitting && !voidUnresolved && !editUnresolved

/** Clears every shell busy flag owned by the remaining feature overlays. */
internal fun darkShellResetRemaining6Busy(current: DarkShellBusyState): DarkShellBusyState =
    current.copy(
        quickEntryBusy = false,
        quickEntryUnknownCommit = false,
        annotationEditingBusy = false,
        routeReplacementBusy = false,
        routeReplacementUnresolved = false,
        importSessionBusy = false,
        importSessionUnknownPending = false,
        tagMerchantBusy = false,
    )

/** Unified dismissal predicate for the quick-entry surface and its Android Back guard. */
internal fun darkQuickEntryDismissBlocked(
    busy: DarkShellBusyState,
    frozenSnapshotPresent: Boolean = false,
): Boolean = busy.quickEntryBusy || busy.quickEntryUnknownCommit || frozenSnapshotPresent

/** True while a frozen route-replacement operation is still unresolved and can be rechecked. */
internal fun darkRouteReplacementUnresolved(
    controllerUnresolved: Boolean,
    storeHasFrozenOperation: Boolean,
): Boolean = controllerUnresolved || storeHasFrozenOperation

/** Keeps the shell route-replacement busy/unresolved flags in sync with controller + hoisted store. */
internal fun darkSyncRouteReplacementBusy(
    current: DarkShellBusyState,
    controllerBusy: Boolean,
    controllerUnresolved: Boolean,
    storeHasFrozenOperation: Boolean,
): DarkShellBusyState =
    current.copy(
        routeReplacementBusy = controllerBusy,
        routeReplacementUnresolved = darkRouteReplacementUnresolved(controllerUnresolved, storeHasFrozenOperation),
    )

/** Android Back dispatch target after nested overlay handlers have had first refusal. */
internal sealed interface DarkShellAndroidBackAction {
    data class InvokeAccountNested(
        val handler: () -> Boolean,
    ) : DarkShellAndroidBackAction

    data class InvokeInsightsNested(
        val handler: () -> Boolean,
    ) : DarkShellAndroidBackAction

    data class DismissOverlay(
        val overlay: DarkShellOverlay,
    ) : DarkShellAndroidBackAction

    data object Unhandled : DarkShellAndroidBackAction
}

/**
 * Pure Android Back priority: an open account flow's nested reconciliation handler wins over
 * dismissing the account flow, and the Insights budget handler wins over the tab/app back fallback
 * whenever no higher-priority modal overlay (or Mine) is on top.
 */
internal fun darkShellAndroidBackAction(
    topOverlay: DarkShellOverlay?,
    showMine: Boolean,
    selectedTab: DarkShellTab,
    accountNestedBackHandler: (() -> Boolean)?,
    insightsNestedBackHandler: (() -> Boolean)?,
): DarkShellAndroidBackAction {
    val accountHandler = accountNestedBackHandler
    val insightsHandler = insightsNestedBackHandler
    return when {
        topOverlay == DarkShellOverlay.ACCOUNT && accountHandler != null ->
            DarkShellAndroidBackAction.InvokeAccountNested(accountHandler)
        topOverlay != null -> DarkShellAndroidBackAction.DismissOverlay(topOverlay)
        showMine -> DarkShellAndroidBackAction.Unhandled
        selectedTab == DarkShellTab.INSIGHTS && insightsHandler != null ->
            DarkShellAndroidBackAction.InvokeInsightsNested(insightsHandler)
        else -> DarkShellAndroidBackAction.Unhandled
    }
}

// ------------------------------------------------------------------ saveable frozen snapshot stores

/**
 * Ledger-scoped in-memory store for the frozen quick-entry UnknownCommit snapshot. The shell hosts
 * it through `rememberSaveable` (ledgerGenerationKey-keyed) so an Activity recreation restores the
 * identity, an overlay disposal never drops it, and only a ledger-generation switch resets it.
 */
internal class DarkSaveableEntryFrozenSnapshotStore(
    var snapshot: DarkEntryFrozenSnapshot? = null,
) : DarkEntryFrozenSnapshotStore {
    override fun read(ledgerId: LedgerId?): DarkEntryFrozenSnapshot? {
        val current = snapshot ?: return null
        val stored = current.ledgerId
        if (ledgerId != null && stored != null && stored != ledgerId.value) return null
        return current
    }

    override fun write(
        ledgerId: LedgerId?,
        snapshot: DarkEntryFrozenSnapshot?,
    ) {
        this.snapshot = snapshot
    }
}

internal fun darkEntryFrozenSnapshotStoreEncode(store: DarkSaveableEntryFrozenSnapshotStore): String = store.snapshot?.encode().orEmpty()

internal fun darkEntryFrozenSnapshotStoreDecode(encoded: String): DarkSaveableEntryFrozenSnapshotStore =
    DarkSaveableEntryFrozenSnapshotStore(
        snapshot = encoded.takeIf { it.isNotEmpty() }?.let { value -> DarkEntryFrozenSnapshot.decodeOrNull(value) },
    )

internal fun darkEntryFrozenSnapshotStoreSaver(): Saver<DarkSaveableEntryFrozenSnapshotStore, String> =
    Saver(
        save = { store -> darkEntryFrozenSnapshotStoreEncode(store) },
        restore = { encoded -> darkEntryFrozenSnapshotStoreDecode(encoded) },
    )

internal fun darkRouteReplacementFrozenOperationStoreEncode(
    store: DarkRouteReplacementFrozenOperationStore,
): String = store.snapshot?.let(::darkEncodeRouteReplacementFrozenOperationSnapshot).orEmpty()

internal fun darkRouteReplacementFrozenOperationStoreDecode(
    encoded: String,
): DarkRouteReplacementFrozenOperationStore =
    DarkRouteReplacementFrozenOperationStore(
        snapshot = encoded.takeIf { it.isNotEmpty() }?.let(::darkDecodeRouteReplacementFrozenOperationSnapshot),
    )

internal fun darkRouteReplacementFrozenOperationStoreSaver(): Saver<DarkRouteReplacementFrozenOperationStore, String> =
    Saver(
        save = { store -> darkRouteReplacementFrozenOperationStoreEncode(store) },
        restore = { encoded -> darkRouteReplacementFrozenOperationStoreDecode(encoded) },
    )

internal fun darkImportSessionUndoOperationStoreEncode(
    store: DarkImportSessionUndoOperationStore,
): String = store.snapshot?.let(::darkEncodeImportSessionUndoOperationSnapshot).orEmpty()

internal fun darkImportSessionUndoOperationStoreDecode(
    encoded: String,
): DarkImportSessionUndoOperationStore =
    DarkImportSessionUndoOperationStore(
        snapshot = encoded.takeIf { it.isNotEmpty() }?.let(::darkDecodeImportSessionUndoOperationSnapshot),
    )

internal fun darkImportSessionUndoOperationStoreSaver(): Saver<DarkImportSessionUndoOperationStore, String> =
    Saver(
        save = { store -> darkImportSessionUndoOperationStoreEncode(store) },
        restore = { encoded -> darkImportSessionUndoOperationStoreDecode(encoded) },
    )

// ------------------------------------------------------------------ snapshot codecs

private const val SHELL_CODEC_NULL = "~"
private const val SHELL_CODEC_PRESENT = "+"

private fun shellCodecEscape(value: String): String =
    buildString(value.length) {
        for (ch in value) {
            when (ch) {
                '%' -> append("%25")
                '\u001F' -> append("%1F")
                '\u001E' -> append("%1E")
                '\n' -> append("%0A")
                '\r' -> append("%0D")
                else -> append(ch)
            }
        }
    }

private fun shellCodecUnescape(value: String): String {
    if (!value.contains('%')) return value
    val builder = StringBuilder(value.length)
    var index = 0
    while (index < value.length) {
        val ch = value[index]
        if (ch == '%' && index + 2 < value.length) {
            val high = value[index + 1].digitToIntOrNull(16)
            val low = value[index + 2].digitToIntOrNull(16)
            if (high != null && low != null) {
                builder.append(((high shl 4) or low).toChar())
                index += 3
                continue
            }
        }
        builder.append(ch)
        index += 1
    }
    return builder.toString()
}

private fun shellCodecJoin(fields: List<String>): String = fields.joinToString("\u001F") { shellCodecEscape(it) }

private fun shellCodecSplit(value: String): List<String> = if (value.isEmpty()) emptyList() else value.split('\u001F').map(::shellCodecUnescape)

private fun shellCodecJoinList(items: List<String>): String = items.joinToString("\u001E") { shellCodecEscape(it) }

private fun shellCodecSplitList(value: String): List<String> = if (value.isEmpty()) emptyList() else value.split('\u001E').map(::shellCodecUnescape)

private fun shellCodecNullable(value: String?): String = if (value == null) SHELL_CODEC_NULL else SHELL_CODEC_PRESENT + value

private fun shellCodecDecodeNullable(field: String): String? =
    when {
        field == SHELL_CODEC_NULL -> null
        field.startsWith(SHELL_CODEC_PRESENT) -> field.substring(SHELL_CODEC_PRESENT.length)
        else -> null
    }

private fun shellCodecIsValidNullable(field: String): Boolean = field == SHELL_CODEC_NULL || field.startsWith(SHELL_CODEC_PRESENT)

private fun shellCodecBool(value: Boolean): String = if (value) "1" else "0"

private fun shellCodecDecodeBool(field: String): Boolean? =
    when (field) {
        "1" -> true
        "0" -> false
        else -> null
    }

// ---- route replacement snapshot

internal fun darkEncodeRouteReplacementFrozenOperationSnapshot(
    snapshot: DarkRouteReplacementFrozenOperationSnapshot,
): String =
    shellCodecJoin(
        listOf(
            "RRS1",
            encodeRouteReplacementRequest(snapshot.request),
            shellCodecNullable(snapshot.transactionId?.value),
            shellCodecNullable(snapshot.preview?.let(::encodeRouteReplacementPreview)),
            shellCodecJoinList(snapshot.transferAccounts.map(::encodePaymentAccountOption)),
            shellCodecBool(snapshot.transferAccountsUnavailable),
            shellCodecNullable(snapshot.previewGeneration?.toString()),
            shellCodecNullable(snapshot.message),
        ),
    )

internal fun darkDecodeRouteReplacementFrozenOperationSnapshot(
    encoded: String,
): DarkRouteReplacementFrozenOperationSnapshot? {
    if (encoded.isEmpty()) return null
    val fields = shellCodecSplit(encoded)
    if (fields.size != 8 || fields[0] != "RRS1") return null
    val request = decodeRouteReplacementRequest(fields[1]) ?: return null
    if (!shellCodecIsValidNullable(fields[2])) return null
    val transactionId = shellCodecDecodeNullable(fields[2])?.takeIf { it.isNotEmpty() }?.let(::TransactionId)
    if (!shellCodecIsValidNullable(fields[3])) return null
    val preview = shellCodecDecodeNullable(fields[3])?.let { token -> decodeRouteReplacementPreview(token) ?: return null }
    val transferAccounts = ArrayList<PaymentAccountOption>()
    for (token in shellCodecSplitList(fields[4])) {
        transferAccounts += decodePaymentAccountOption(token) ?: return null
    }
    val transferAccountsUnavailable = shellCodecDecodeBool(fields[5]) ?: return null
    if (!shellCodecIsValidNullable(fields[6])) return null
    val previewGeneration =
        shellCodecDecodeNullable(fields[6])?.let { token -> token.toIntOrNull() ?: return null }
    if (!shellCodecIsValidNullable(fields[7])) return null
    val message = shellCodecDecodeNullable(fields[7])
    return DarkRouteReplacementFrozenOperationSnapshot(
        request = request,
        transactionId = transactionId,
        preview = preview,
        transferAccounts = transferAccounts,
        transferAccountsUnavailable = transferAccountsUnavailable,
        previewGeneration = previewGeneration,
        message = message,
    )
}

private fun encodeRouteReplacementRequest(request: ImportRouteReplacementRequest): String =
    shellCodecJoin(
        listOf(
            "req",
            request.identity.ledgerId.value,
            request.identity.requestId.value,
            request.candidateId.value,
            request.expectedContentHash,
            request.expectedLatestRouteSequence.toString(),
            request.expectedCurrentVersionId.value,
            encodeRouteReplacementTarget(request.target),
            request.createdAt,
        ),
    )

private fun decodeRouteReplacementRequest(encoded: String): ImportRouteReplacementRequest? {
    val fields = shellCodecSplit(encoded)
    if (fields.size != 9 || fields[0] != "req") return null
    val target = decodeRouteReplacementTarget(fields[7]) ?: return null
    return ImportRouteReplacementRequest(
        identity = ImportRequestIdentity(LedgerId(fields[1]), ImportRequestId(fields[2])),
        candidateId = ImportCandidateId(fields[3]),
        expectedContentHash = fields[4],
        expectedLatestRouteSequence = fields[5].toIntOrNull() ?: return null,
        expectedCurrentVersionId = TransactionVersionId(fields[6]),
        target = target,
        createdAt = fields[8],
    )
}

private fun encodeRouteReplacementTarget(target: ImportRouteReplacementTarget): String =
    when (target) {
        is ImportRouteReplacementTarget.CompleteOwnTransfer ->
            shellCodecJoin(listOf("T", target.fromAccountId.value, target.toAccountId.value))
        is ImportRouteReplacementTarget.LinkedRefund ->
            shellCodecJoin(listOf("L", target.originalTransactionId.value, target.destinationAccountId.value))
    }

private fun decodeRouteReplacementTarget(encoded: String): ImportRouteReplacementTarget? {
    val fields = shellCodecSplit(encoded)
    return when {
        fields.size == 3 && fields[0] == "T" ->
            ImportRouteReplacementTarget.CompleteOwnTransfer(
                fromAccountId = AccountId(fields[1]),
                toAccountId = AccountId(fields[2]),
            )
        fields.size == 3 && fields[0] == "L" ->
            ImportRouteReplacementTarget.LinkedRefund(
                originalTransactionId = TransactionId(fields[1]),
                destinationAccountId = AccountId(fields[2]),
            )
        else -> null
    }
}

private fun encodeRouteReplacementPreview(preview: ImportRouteReplacementPreview): String =
    shellCodecJoin(
        listOf(
            "prv",
            preview.candidateId.value,
            preview.transactionId.value,
            preview.candidateKind,
            preview.providerFormat,
            preview.sourceId,
            shellCodecNullable(preview.sourceRouteKind),
            preview.currentVersionId.value,
            preview.expectedContentHash,
            preview.authorizedRouteSequence.toString(),
            preview.latestRouteSequence.toString(),
            preview.direction.name,
            shellCodecJoinList(preview.legs.map(::encodeRouteReplacementPreviewLeg)),
            encodeRouteReplacementPreviewOffer(preview.offer),
        ),
    )

private fun decodeRouteReplacementPreview(encoded: String): ImportRouteReplacementPreview? {
    val fields = shellCodecSplit(encoded)
    if (fields.size != 14 || fields[0] != "prv") return null
    if (!shellCodecIsValidNullable(fields[6])) return null
    val direction =
        ImportRouteReplacementPreviewDirection.entries.firstOrNull { it.name == fields[11] } ?: return null
    val legs = ArrayList<ImportRouteReplacementPreviewLeg>()
    for (token in shellCodecSplitList(fields[12])) {
        legs += decodeRouteReplacementPreviewLeg(token) ?: return null
    }
    val offer = decodeRouteReplacementPreviewOffer(fields[13]) ?: return null
    return ImportRouteReplacementPreview(
        candidateId = ImportCandidateId(fields[1]),
        transactionId = TransactionId(fields[2]),
        candidateKind = fields[3],
        providerFormat = fields[4],
        sourceId = fields[5],
        sourceRouteKind = shellCodecDecodeNullable(fields[6]),
        currentVersionId = TransactionVersionId(fields[7]),
        expectedContentHash = fields[8],
        authorizedRouteSequence = fields[9].toIntOrNull() ?: return null,
        latestRouteSequence = fields[10].toIntOrNull() ?: return null,
        direction = direction,
        legs = legs,
        offer = offer,
    )
}

private fun encodeRouteReplacementPreviewLeg(leg: ImportRouteReplacementPreviewLeg): String =
    shellCodecJoin(
        listOf(
            leg.accountId.value,
            leg.amountMinor.toString(),
            leg.currencyCode,
            leg.currencyPrecision.toString(),
            leg.role.name,
        ),
    )

private fun decodeRouteReplacementPreviewLeg(encoded: String): ImportRouteReplacementPreviewLeg? {
    val fields = shellCodecSplit(encoded)
    if (fields.size != 5) return null
    val role = ImportRouteReplacementPreviewLegRole.entries.firstOrNull { it.name == fields[4] } ?: return null
    return ImportRouteReplacementPreviewLeg(
        accountId = AccountId(fields[0]),
        amountMinor = fields[1].toLongOrNull() ?: return null,
        currencyCode = fields[2],
        currencyPrecision = fields[3].toIntOrNull() ?: return null,
        role = role,
    )
}

private fun encodeRouteReplacementPreviewOffer(offer: ImportRouteReplacementPreviewOffer): String =
    when (offer) {
        is ImportRouteReplacementPreviewOffer.CompleteOwnTransfer ->
            shellCodecJoin(
                listOf(
                    "T",
                    shellCodecNullable(offer.fixedFromAccountId?.value),
                    shellCodecNullable(offer.fixedToAccountId?.value),
                    offer.routeKindStorage,
                ),
            )
        is ImportRouteReplacementPreviewOffer.LinkedRefund ->
            shellCodecJoin(
                listOf(
                    "L",
                    offer.destinationAccountId.value,
                    offer.routeKindStorage,
                ),
            )
    }

private fun decodeRouteReplacementPreviewOffer(encoded: String): ImportRouteReplacementPreviewOffer? {
    val fields = shellCodecSplit(encoded)
    return when {
        fields.size == 4 && fields[0] == "T" -> {
            if (!shellCodecIsValidNullable(fields[1]) || !shellCodecIsValidNullable(fields[2])) return null
            ImportRouteReplacementPreviewOffer.CompleteOwnTransfer(
                fixedFromAccountId = shellCodecDecodeNullable(fields[1])?.takeIf { it.isNotEmpty() }?.let(::AccountId),
                fixedToAccountId = shellCodecDecodeNullable(fields[2])?.takeIf { it.isNotEmpty() }?.let(::AccountId),
                routeKindStorage = fields[3],
            )
        }
        fields.size == 3 && fields[0] == "L" ->
            ImportRouteReplacementPreviewOffer.LinkedRefund(
                destinationAccountId = AccountId(fields[1]),
                routeKindStorage = fields[2],
            )
        else -> null
    }
}

private fun encodePaymentAccountOption(option: PaymentAccountOption): String =
    shellCodecJoin(
        listOf(
            option.accountId.value,
            option.currency.code,
            option.currency.precision.toString(),
            option.label,
        ),
    )

private fun decodePaymentAccountOption(encoded: String): PaymentAccountOption? {
    val fields = shellCodecSplit(encoded)
    if (fields.size != 4) return null
    val precision = fields[2].toIntOrNull() ?: return null
    val currency = runCatching { CurrencyUnit(fields[1], precision) }.getOrNull() ?: return null
    return PaymentAccountOption(
        accountId = AccountId(fields[0]),
        currency = currency,
        label = fields[3],
    )
}

// ---- import-session undo snapshot

internal fun darkEncodeImportSessionUndoOperationSnapshot(
    snapshot: DarkImportSessionUndoOperationSnapshot,
): String =
    shellCodecJoin(
        listOf(
            "UOS1",
            encodeImportSessionUndoRequest(snapshot.request),
            shellCodecNullable(snapshot.previewGeneration?.toString()),
            shellCodecNullable(snapshot.message),
            snapshot.selectedInputRef,
            shellCodecNullable(snapshot.detail?.let(::encodeImportSessionDetail)),
            shellCodecNullable(snapshot.undoPreview?.let(::encodeImportSessionUndoPreview)),
        ),
    )

internal fun darkDecodeImportSessionUndoOperationSnapshot(
    encoded: String,
): DarkImportSessionUndoOperationSnapshot? {
    if (encoded.isEmpty()) return null
    val fields = shellCodecSplit(encoded)
    if (fields.size != 7 || fields[0] != "UOS1") return null
    val request = decodeImportSessionUndoRequest(fields[1]) ?: return null
    if (!shellCodecIsValidNullable(fields[2]) || !shellCodecIsValidNullable(fields[3])) return null
    val previewGeneration =
        shellCodecDecodeNullable(fields[2])?.let { token -> token.toIntOrNull() ?: return null }
    val message = shellCodecDecodeNullable(fields[3])
    if (!shellCodecIsValidNullable(fields[5]) || !shellCodecIsValidNullable(fields[6])) return null
    val detail = shellCodecDecodeNullable(fields[5])?.let { token -> decodeImportSessionDetail(token) ?: return null }
    val undoPreview =
        shellCodecDecodeNullable(fields[6])?.let { token -> decodeImportSessionUndoPreview(token) ?: return null }
    return DarkImportSessionUndoOperationSnapshot(
        request = request,
        previewGeneration = previewGeneration,
        message = message,
        selectedInputRef = fields[4],
        detail = detail,
        undoPreview = undoPreview,
    )
}

private fun encodeImportSessionUndoRequest(request: ImportSessionUndoRequest): String =
    shellCodecJoin(
        listOf(
            "ur",
            request.ledgerId.value,
            request.requestId.value,
            request.inputRef,
            shellCodecJoinList(request.members.map(::encodeImportSessionUndoMember)),
            "explicit_manual_save",
        ),
    )

private fun decodeImportSessionUndoRequest(encoded: String): ImportSessionUndoRequest? {
    val fields = shellCodecSplit(encoded)
    if (fields.size != 6 || fields[0] != "ur") return null
    val members = ArrayList<ImportSessionUndoMember>()
    for (token in shellCodecSplitList(fields[4])) {
        members += decodeImportSessionUndoMember(token) ?: return null
    }
    return ImportSessionUndoRequest(
        ledgerId = LedgerId(fields[1]),
        requestId = RequestId(fields[2]),
        inputRef = fields[3],
        members = members,
        confirmation = ExplicitManualSave,
    )
}

private fun encodeImportSessionUndoMember(member: ImportSessionUndoMember): String =
    shellCodecJoin(
        listOf(
            member.candidateId,
            member.transactionId,
            shellCodecNullable(member.initialVersionId),
            member.authorizedRouteSequence.toString(),
            member.voidSequence.toString(),
        ),
    )

private fun decodeImportSessionUndoMember(encoded: String): ImportSessionUndoMember? {
    val fields = shellCodecSplit(encoded)
    if (fields.size != 5 || !shellCodecIsValidNullable(fields[2])) return null
    return ImportSessionUndoMember(
        candidateId = fields[0],
        transactionId = fields[1],
        initialVersionId = shellCodecDecodeNullable(fields[2]),
        authorizedRouteSequence = fields[3].toLongOrNull() ?: return null,
        voidSequence = fields[4].toLongOrNull() ?: return null,
    )
}

private fun encodeImportSessionUndoBlock(block: ImportSessionUndoBlock): String =
    shellCodecJoin(
        listOf(
            block.kind.name,
            shellCodecNullable(block.candidateId),
            shellCodecNullable(block.transactionId),
        ),
    )

private fun decodeImportSessionUndoBlock(encoded: String): ImportSessionUndoBlock? {
    val fields = shellCodecSplit(encoded)
    if (fields.size != 3 || !shellCodecIsValidNullable(fields[1]) || !shellCodecIsValidNullable(fields[2])) return null
    val kind = ImportSessionUndoBlockKind.entries.firstOrNull { it.name == fields[0] } ?: return null
    return ImportSessionUndoBlock(
        kind = kind,
        candidateId = shellCodecDecodeNullable(fields[1]),
        transactionId = shellCodecDecodeNullable(fields[2]),
    )
}

private fun encodeImportSessionUndoPreview(preview: ImportSessionUndoPreviewResult): String =
    when (preview) {
        is ImportSessionUndoPreviewResult.Available ->
            shellCodecJoin(
                listOf(
                    "uA",
                    preview.scopeId,
                    preview.fingerprint,
                    shellCodecJoinList(preview.members.map(::encodeImportSessionUndoMember)),
                    shellCodecJoinList(preview.blocks.map(::encodeImportSessionUndoBlock)),
                ),
            )
        is ImportSessionUndoPreviewResult.SessionNotFound ->
            shellCodecJoin(listOf("uS", preview.ledgerId.value, preview.inputRef))
        ImportSessionUndoPreviewResult.NothingToUndo -> shellCodecJoin(listOf("uN"))
    }

private fun decodeImportSessionUndoPreview(encoded: String): ImportSessionUndoPreviewResult? {
    val fields = shellCodecSplit(encoded)
    return when {
        fields.size == 5 && fields[0] == "uA" -> {
            val members = ArrayList<ImportSessionUndoMember>()
            for (token in shellCodecSplitList(fields[3])) {
                members += decodeImportSessionUndoMember(token) ?: return null
            }
            val blocks = ArrayList<ImportSessionUndoBlock>()
            for (token in shellCodecSplitList(fields[4])) {
                blocks += decodeImportSessionUndoBlock(token) ?: return null
            }
            ImportSessionUndoPreviewResult.Available(
                scopeId = fields[1],
                fingerprint = fields[2],
                members = members,
                blocks = blocks,
            )
        }
        fields.size == 3 && fields[0] == "uS" ->
            ImportSessionUndoPreviewResult.SessionNotFound(
                ledgerId = LedgerId(fields[1]),
                inputRef = fields[2],
            )
        fields.size == 1 && fields[0] == "uN" -> ImportSessionUndoPreviewResult.NothingToUndo
        else -> null
    }
}

private fun encodeImportSessionDetail(detail: ImportSessionDetail): String =
    when (detail) {
        is ImportSessionDetail.Recorded ->
            shellCodecJoin(listOf("dR", encodeImportSessionRecovery(detail.recovery)))
        is ImportSessionDetail.Aggregated ->
            shellCodecJoin(
                listOf(
                    "dA",
                    detail.inputRef,
                    shellCodecJoinList(detail.items.map(::encodeImportSessionItemRecord)),
                    shellCodecJoinList(detail.unprovenRows.map(::encodeImportSessionUnprovenRow)),
                ),
            )
    }

private fun decodeImportSessionDetail(encoded: String): ImportSessionDetail? {
    val fields = shellCodecSplit(encoded)
    return when {
        fields.size == 2 && fields[0] == "dR" -> {
            val recovery = decodeImportSessionRecovery(fields[1]) ?: return null
            ImportSessionDetail.Recorded(recovery = recovery)
        }
        fields.size == 4 && fields[0] == "dA" -> {
            val items = ArrayList<ImportSessionItemRecord>()
            for (token in shellCodecSplitList(fields[2])) {
                items += decodeImportSessionItemRecord(token) ?: return null
            }
            val rows = ArrayList<ImportSessionUnprovenRow>()
            for (token in shellCodecSplitList(fields[3])) {
                rows += decodeImportSessionUnprovenRow(token) ?: return null
            }
            ImportSessionDetail.Aggregated(
                inputRef = fields[1],
                items = items,
                unprovenRows = rows,
            )
        }
        else -> null
    }
}

private fun encodeImportSessionRecovery(recovery: ImportSessionRecovery): String =
    shellCodecJoin(
        listOf(
            recovery.inputRef,
            recovery.formatId,
            shellCodecNullable(recovery.expectedRecordCount?.toString()),
            recovery.createdAt,
            shellCodecJoinList(recovery.items.map(::encodeImportSessionItemRecord)),
            shellCodecJoinList(recovery.unprovenRows.map(::encodeImportSessionUnprovenRow)),
            recovery.unlocatedRecordCount.toString(),
        ),
    )

private fun decodeImportSessionRecovery(encoded: String): ImportSessionRecovery? {
    val fields = shellCodecSplit(encoded)
    if (fields.size != 7 || !shellCodecIsValidNullable(fields[2])) return null
    val expectedRecordCount =
        shellCodecDecodeNullable(fields[2])?.let { token -> token.toLongOrNull() ?: return null }
    val items = ArrayList<ImportSessionItemRecord>()
    for (token in shellCodecSplitList(fields[4])) {
        items += decodeImportSessionItemRecord(token) ?: return null
    }
    val rows = ArrayList<ImportSessionUnprovenRow>()
    for (token in shellCodecSplitList(fields[5])) {
        rows += decodeImportSessionUnprovenRow(token) ?: return null
    }
    return ImportSessionRecovery(
        inputRef = fields[0],
        formatId = fields[1],
        expectedRecordCount = expectedRecordCount,
        createdAt = fields[3],
        items = items,
        unprovenRows = rows,
        unlocatedRecordCount = fields[6].toLongOrNull() ?: return null,
    )
}

private fun encodeImportSessionItemRecord(item: ImportSessionItemRecord): String =
    shellCodecJoin(
        listOf(
            item.recordOrdinal.toString(),
            item.disposition.name,
            shellCodecBool(item.selected),
            shellCodecNullable(item.intakeRequestId),
            shellCodecNullable(item.sourceId),
            shellCodecNullable(item.reviewMarker),
            shellCodecNullable(item.diagnosticCode),
            shellCodecNullable(item.diagnosticSeverity),
            shellCodecNullable(item.diagnosticScope),
            shellCodecNullable(item.diagnosticFieldRole),
            item.provenance.name,
            shellCodecNullable(item.confirmedTransactionId),
            shellCodecNullable(item.confirmedAt),
            shellCodecNullable(item.confirmedEffective?.let(::shellCodecBool)),
        ),
    )

private fun decodeImportSessionItemRecord(encoded: String): ImportSessionItemRecord? {
    val fields = shellCodecSplit(encoded)
    if (fields.size != 14) return null
    val nullableIndexes = listOf(3, 4, 5, 6, 7, 8, 9, 11, 12, 13)
    if (nullableIndexes.any { !shellCodecIsValidNullable(fields[it]) }) return null
    val disposition =
        ImportSessionItemDisposition.entries.firstOrNull { it.name == fields[1] } ?: return null
    val provenance =
        ImportSessionItemProvenance.entries.firstOrNull { it.name == fields[10] } ?: return null
    val selected = shellCodecDecodeBool(fields[2]) ?: return null
    val confirmedEffectiveField = shellCodecDecodeNullable(fields[13])
    val confirmedEffective = confirmedEffectiveField?.let { shellCodecDecodeBool(it) ?: return null }
    return ImportSessionItemRecord(
        recordOrdinal = fields[0].toIntOrNull() ?: return null,
        disposition = disposition,
        selected = selected,
        intakeRequestId = shellCodecDecodeNullable(fields[3]),
        sourceId = shellCodecDecodeNullable(fields[4]),
        reviewMarker = shellCodecDecodeNullable(fields[5]),
        diagnosticCode = shellCodecDecodeNullable(fields[6]),
        diagnosticSeverity = shellCodecDecodeNullable(fields[7]),
        diagnosticScope = shellCodecDecodeNullable(fields[8]),
        diagnosticFieldRole = shellCodecDecodeNullable(fields[9]),
        provenance = provenance,
        confirmedTransactionId = shellCodecDecodeNullable(fields[11]),
        confirmedAt = shellCodecDecodeNullable(fields[12]),
        confirmedEffective = confirmedEffective,
    )
}

private fun encodeImportSessionUnprovenRow(row: ImportSessionUnprovenRow): String = shellCodecJoin(listOf(row.recordOrdinal.toString(), row.sourceId))

private fun decodeImportSessionUnprovenRow(encoded: String): ImportSessionUnprovenRow? {
    val fields = shellCodecSplit(encoded)
    if (fields.size != 2) return null
    return ImportSessionUnprovenRow(
        recordOrdinal = fields[0].toIntOrNull() ?: return null,
        sourceId = fields[1],
    )
}
