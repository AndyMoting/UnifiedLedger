package com.unifiedledger.ui

import com.unifiedledger.application.CatalogSnapshotView
import com.unifiedledger.application.CreationEntry
import com.unifiedledger.application.ExplicitlyConfirmedTransactionCorrection
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.TransactionCorrectionRequestSnapshot
import com.unifiedledger.application.TransactionDetail
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.P705FailureCode
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.domain.VoidReasonCode
import kotlin.time.Instant

// P7-05 correction/void surface value models and pure host helpers (D-156; spec sections 3-4).
// These carry no Compose, no IO and no logging; the void/restore reason and its note are only ever
// carried, never printed (V-21).

/**
 * P7-05.B (spec sections 3.2/4.4): the host-resolved old-value snapshot of the correction target.
 * Resolved by the host from the authoritative current-version detail plus the current catalog, it
 * carries the CAS token the commit must send (`currentVersionId`) together with the old display
 * values the difference preview shows.
 */
data class TransactionEditOrigin(
    val transactionId: TransactionId,
    val currentVersionId: TransactionVersionId,
    val note: String?,
    val statisticsAt: Instant,
    val amountText: String,
    val categoryId: CategoryId?,
    val fundingAccountId: AccountId?,
    /**
     * P7-05.B (slice 1b Piece 4; the Piece 3 residual): the transaction's OWN currency, resolved by
     * the host from the detail legs. It retires the previous "format with the ledger default"
     * assumption of the difference preview and the commit amount parse (multi-currency correction
     * stays out of first-slice scope, but a transaction whose funding account is a non-default
     * currency must still be previewed and parsed at its own precision). `null` for legacy
     * constructions; the composition call site then falls back to the ledger default.
     */
    val currency: CurrencyUnit? = null,
)

/** The corrected fields of the frozen first-slice set, in the preview's display order. */
enum class TransactionEditField {
    NOTE,
    STATISTICS_AT,
    AMOUNT,
    CATEGORY,
    FUNDING_ACCOUNT,
}

/** One difference-preview line: the old and the new display text of one corrected field. */
data class TransactionEditFieldDiff(
    val field: TransactionEditField,
    val oldText: String,
    val newText: String,
) {
    val changed: Boolean get() = oldText != newText
}

/**
 * P7-05.B (spec section 4.4): the pure field-by-field difference preview. It is a display-only
 * read — a preview is never a commit permission (spec section 3.2): only an explicit confirm
 * allocates the intent, and only the `expectedCurrentVersionId` CAS can accept it.
 */
data class TransactionEditPreview(
    val fields: List<TransactionEditFieldDiff>,
)

/**
 * P7-05.C (DP-11; spec section 3.3): the void/restore reason form draft. The reason is mandatory
 * and its domain representation is the single [com.unifiedledger.domain.VoidReason] type (typed
 * code + optional bounded note); the draft only holds the typed text until confirmation.
 */
data class VoidReasonDraft(
    val code: VoidReasonCode? = null,
    val note: String = "",
)

/** The typed void/restore reason field write (DP-11). */
sealed interface VoidReasonFieldUpdate {
    data class Code(
        val code: VoidReasonCode,
    ) : VoidReasonFieldUpdate

    data class Note(
        val text: String,
    ) : VoidReasonFieldUpdate
}

/** Pure reason-draft write. */
fun VoidReasonDraft.withUpdate(update: VoidReasonFieldUpdate): VoidReasonDraft =
    when (update) {
        is VoidReasonFieldUpdate.Code -> copy(code = update.code)
        is VoidReasonFieldUpdate.Note -> copy(note = update.text)
    }

/**
 * P7-05 (spec section 4.2/4.4): the typed outcome banner of a P7-05 operation surface. The
 * `StaleCurrentVersion` and `RequestIdentityConflict` outcomes are their own variants and are
 * never folded into [Rejected]. A lost commit is not a notice: it leaves the surface in its
 * submitting marker (the `UnknownCommit` discipline — no auto-retry, no requestId swap, no leaving),
 * so no "unknown" banner is fabricated.
 */
sealed interface P705Notice {
    data class Rejected(
        val code: P705FailureCode,
    ) : P705Notice

    data object StaleCurrentVersion : P705Notice

    data class RequestIdentityConflict(
        val requestId: RequestId,
    ) : P705Notice
}

/**
 * P7-05.B (spec section 4.2): the correction request's frozen snapshot column set, for the
 * resolver comparison.
 *
 * It carries the transfer slice's two columns as well: the resolver compares the whole snapshot
 * column for column. Omitting them here makes the attempted snapshot disagree with the stored row
 * (which carries the real destination account and fee), so a lost transfer commit is reported as
 * `RequestIdentityConflict` — a false conflict. An ordinary correction keeps `null`/`0`, exactly
 * as its row stores them.
 */
internal fun ExplicitlyConfirmedTransactionCorrection.toRequestSnapshot(): TransactionCorrectionRequestSnapshot =
    TransactionCorrectionRequestSnapshot(
        ledgerId = ledgerId,
        transactionId = transactionId,
        expectedCurrentVersionId = expectedCurrentVersionId,
        note = note,
        statisticsAt = statisticsAt,
        amount = amount,
        categoryId = categoryId,
        fundingAccountId = fundingAccountId,
        destinationAccountId = destinationAccountId?.value,
        feeMinor = feeMinor,
    )

/**
 * P7-05 (D-228; transfer spec sections 3/8.3): which correction surface a detail page's edit entry
 * opens, and the origin that seeds it.
 *
 * The transfer shape is tested FIRST and wins, because a transfer's legs also satisfy the ordinary
 * resolver while the ordinary origin has no representation for the second account or the fee.
 * An ordinary target can never resolve as a transfer — its positive leg belongs to a posting
 * account, not to a manageable asset — so the two shapes stay disjoint.
 *
 * A transfer-shaped transaction never falls back to the ordinary form. When the transfer shape does
 * not resolve, the answer is `null` and the detail page renders no entry at all.
 */
internal sealed interface TransactionEditEntrance {
    data class Transfer(
        val origin: TransferCorrectionOrigin,
    ) : TransactionEditEntrance

    data class Ordinary(
        val origin: TransactionEditOrigin,
    ) : TransactionEditEntrance
}

/**
 * P7-05.B (spec section 3.2): the host-resolved old-value snapshot of the correction target,
 * derived from the authoritative detail payload plus the current catalog. The CAS token
 * ([TransactionDetail.currentVersionId]) rides the detail; the amount is the detail's positive leg
 * formatted at ITS OWN currency precision; the category/funding references are resolved against the
 * current catalog by their posting-account mapping, since the detail legs carry names rather than
 * ids. `null` when the amount leg or its currency cannot be resolved, so the caller offers no edit
 * affordance instead of a dead button.
 */
internal fun transactionEditOriginFromDetail(
    detail: TransactionDetail,
    snapshot: CatalogSnapshotView,
): TransactionEditOrigin? {
    val amountLeg = detail.legs.firstOrNull { it.amount.minorUnits > 0L } ?: return null
    val currency = amountLeg.amount.currency
    val fundingAccountId =
        detail.legs
            .firstOrNull { leg -> snapshot.manageableAccounts.any { it.accountId == leg.accountId && it.kind == AccountKind.ASSET } }
            ?.accountId
    val categoryId =
        detail.legs
            .firstNotNullOfOrNull { leg -> snapshot.categories.firstOrNull { it.postingAccountId == leg.accountId }?.categoryId }
    return TransactionEditOrigin(
        transactionId = detail.transactionId,
        currentVersionId = detail.currentVersionId,
        note = detail.note,
        statisticsAt = detail.statisticsAt,
        amountText = formatMinorUnits(amountLeg.amount.minorUnits, currency.precision),
        categoryId = categoryId,
        fundingAccountId = fundingAccountId,
        currency = currency,
    )
}

/**
 * The entrance decision of one detail page; `null` means the entry cannot be offered honestly.
 *
 * D-372 batch 4: an import-created record has no edit entrance unless the detail payload's single
 * eligibility fact says so. The fact comes from the data layer's one admission read, so this file
 * never restates provider fields, and the open path here uses the same criterion as the detail
 * page's rendered gate (`detailCorrectionAffordancesVisible`). The void path is untouched: it never
 * routes through this function.
 */
internal fun transactionEditEntrance(
    detail: TransactionDetail,
    snapshot: CatalogSnapshotView,
): TransactionEditEntrance? {
    if (detail.creationEntry == CreationEntry.IMPORT_CREATED && !detail.importFieldCorrectionEligible) return null
    transferCorrectionOriginFromDetail(detail, snapshot)?.let { return TransactionEditEntrance.Transfer(it) }
    if (detail.kind == TransactionKind.ACCOUNT_TRANSFER) return null
    val ordinary = transactionEditOriginFromDetail(detail, snapshot) ?: return null
    return TransactionEditEntrance.Ordinary(ordinary)
}
