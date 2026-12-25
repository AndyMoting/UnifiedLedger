package com.unifiedledger.ui.shell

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
import com.unifiedledger.application.PaymentAccountOption
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionVersionId

// ---- route replacement snapshot / bounded request handle

internal data class DarkRouteReplacementFrozenHandle(
    val request: ImportRouteReplacementRequest,
    val transactionId: TransactionId?,
    val previewGeneration: Int?,
    val message: String?,
    val diagnostic: String?,
)

/**
 * Bounded saved-state representation: carries the exact frozen request plus small scalars, never
 * the preview or transferAccount lists (those live only in [DarkPendingOperationsHost] memory).
 */
internal fun darkEncodeRouteReplacementFrozenOperationHandle(
    snapshot: DarkRouteReplacementFrozenOperationSnapshot,
): String =
    shellCodecJoin(
        listOf(
            "RRS2",
            encodeRouteReplacementRequest(snapshot.request),
            shellCodecNullable(snapshot.transactionId?.value),
            shellCodecNullable(snapshot.previewGeneration?.toString()),
            shellCodecNullable(snapshot.message),
            shellCodecNullable(snapshot.diagnostic),
        ),
    )

internal fun darkDecodeRouteReplacementFrozenOperationHandle(
    encoded: String,
): DarkRouteReplacementFrozenHandle? {
    if (encoded.isEmpty()) return null
    val fields = shellCodecSplit(encoded) ?: return null
    if (fields.size != 6 || fields[0] != "RRS2") return null
    val request = decodeRouteReplacementRequest(fields[1]) ?: return null
    if (
        !shellCodecIsValidNullable(fields[2]) ||
        !shellCodecIsValidNullable(fields[3]) ||
        !shellCodecIsValidNullable(fields[4]) ||
        !shellCodecIsValidNullable(fields[5])
    ) {
        return null
    }
    val transactionId = shellCodecDecodeNullable(fields[2])?.takeIf { it.isNotEmpty() }?.let(::TransactionId)
    val previewGeneration =
        shellCodecDecodeNullable(fields[3])?.let { token -> token.toIntOrNull()?.takeIf { it >= 0 } ?: return null }
    return DarkRouteReplacementFrozenHandle(
        request = request,
        transactionId = transactionId,
        previewGeneration = previewGeneration,
        message = shellCodecDecodeNullable(fields[4]),
        diagnostic = shellCodecDecodeNullable(fields[5]),
    )
}

internal fun darkEncodeRouteReplacementFrozenOperationSnapshot(
    snapshot: DarkRouteReplacementFrozenOperationSnapshot,
): String = darkEncodeRouteReplacementFrozenOperationHandle(snapshot)

/**
 * Legacy full-snapshot decode retained for explicit callers; the shell's saveable store always
 * uses the bounded [darkEncodeRouteReplacementFrozenOperationHandle] path instead.
 */
internal fun darkDecodeRouteReplacementFrozenOperationSnapshot(
    encoded: String,
): DarkRouteReplacementFrozenOperationSnapshot? {
    val handle = darkDecodeRouteReplacementFrozenOperationHandle(encoded) ?: return null
    return DarkRouteReplacementFrozenOperationSnapshot(
        request = handle.request,
        transactionId = handle.transactionId,
        preview = null,
        transferAccounts = emptyList(),
        transferAccountsUnavailable = false,
        previewGeneration = handle.previewGeneration,
        message = handle.message,
        diagnostic = handle.diagnostic,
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
    val fields = shellCodecSplit(encoded) ?: return null
    if (fields.size != 9 || fields[0] != "req") return null
    if (
        fields[1].isEmpty() ||
        fields[2].isEmpty() ||
        fields[3].isEmpty() ||
        fields[4].isEmpty() ||
        fields[6].isEmpty() ||
        fields[8].isEmpty()
    ) {
        return null
    }
    val expectedLatestRouteSequence = fields[5].toIntOrNull()?.takeIf { it >= 0 } ?: return null
    val target = decodeRouteReplacementTarget(fields[7]) ?: return null
    return ImportRouteReplacementRequest(
        identity = ImportRequestIdentity(LedgerId(fields[1]), ImportRequestId(fields[2])),
        candidateId = ImportCandidateId(fields[3]),
        expectedContentHash = fields[4],
        expectedLatestRouteSequence = expectedLatestRouteSequence,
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
    val fields = shellCodecSplit(encoded) ?: return null
    return when {
        fields.size == 3 && fields[0] == "T" && fields[1].isNotEmpty() && fields[2].isNotEmpty() ->
            ImportRouteReplacementTarget.CompleteOwnTransfer(
                fromAccountId = AccountId(fields[1]),
                toAccountId = AccountId(fields[2]),
            )
        fields.size == 3 && fields[0] == "L" && fields[1].isNotEmpty() && fields[2].isNotEmpty() ->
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
    val fields = shellCodecSplit(encoded) ?: return null
    if (fields.size != 14 || fields[0] != "prv") return null
    if (!shellCodecIsValidNullable(fields[6])) return null
    val direction =
        ImportRouteReplacementPreviewDirection.entries.firstOrNull { it.name == fields[11] } ?: return null
    val legTokens = shellCodecSplitList(fields[12]) ?: return null
    val legs = ArrayList<ImportRouteReplacementPreviewLeg>()
    for (token in legTokens) {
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
    val fields = shellCodecSplit(encoded) ?: return null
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
    val fields = shellCodecSplit(encoded) ?: return null
    return when {
        fields.size == 4 && fields[0] == "T" -> {
            if (!shellCodecIsValidNullable(fields[1]) || !shellCodecIsValidNullable(fields[2])) return null
            ImportRouteReplacementPreviewOffer.CompleteOwnTransfer(
                fixedFromAccountId = shellCodecDecodeNullable(fields[1])?.takeIf { it.isNotEmpty() }?.let(::AccountId),
                fixedToAccountId = shellCodecDecodeNullable(fields[2])?.takeIf { it.isNotEmpty() }?.let(::AccountId),
                routeKindStorage = fields[3],
            )
        }
        fields.size == 3 && fields[0] == "L" && fields[1].isNotEmpty() ->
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
    val fields = shellCodecSplit(encoded) ?: return null
    if (fields.size != 4) return null
    val precision = fields[2].toIntOrNull() ?: return null
    val currency = runCatching { CurrencyUnit(fields[1], precision) }.getOrNull() ?: return null
    return PaymentAccountOption(
        accountId = AccountId(fields[0]),
        currency = currency,
        label = fields[3],
    )
}
