package com.unifiedledger.application

import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionVersionId

/**
 * D-372 batch 4: the READ-ONLY preview of the two one-way replacements the approved scope allows.
 *
 * The entry lives on the transaction detail only. The host calls [ImportRouteReplacementPreviewReadPort.preview]
 * under a separate lease on the graph generation captured by the detail read. The data adapter takes
 * one ledger-scoped SQL read snapshot of all preview inputs (candidate/lineage, current version,
 * content hash, route sequences, direction legs and current catalog rows); the preview does not claim
 * that the separate detail reads share that SQL snapshot.
 *
 * This preview is NEVER commit permission. It exists so the detail can decide whether to render the
 * replacement entry and what to show; the `route_replace` command re-reads the complete stored
 * snapshot inside its own claim transaction and can still reject the intent (D-143 V-2, D-372 plan
 * line 138). The caller must NOT persist the preview as authority, must NOT use it to skip the
 * commit-time revalidation, and must NOT auto-retry an Unknown result: an Unknown outcome keeps the
 * original request and is checked by hand, exactly like every other import command.
 *
 * Eligibility is fail-closed and shares the commit gate's evidence:
 * - the SAME transaction-keyed creation lineage the writer reads (`selectRouteReplacementTarget`);
 * - the source's OWN session-item triple `input_ref` + `record_ordinal` + `source_id` joined to an
 *   `intake_disposition='intaken'` item of the SAME session (`selectRouteReplacementSessionFormat`,
 *   never a bare header, another session's replay or a same-`source_id` item at another ordinal);
 * - the trusted D-372 provider formats only ([IMPORT_D372_SESSION_FORMATS]); CMB/CCB and
 *   pre-session/unverified sources are never offered;
 * - the latest route revision must equal the creation confirmation's authorized route sequence;
 * - the current version's real asset leg must be the single owned/real/active ASSET leg in the
 *   current persisted catalog, with an ordinary balanced two-leg shape;
 * - only the approved ordinary income/expense -> complete own transfer and refund-fallback ->
 *   linked refund shapes are offered. The reverse directions are out of scope.
 *
 * The port allocates no ids and writes no row.
 */
enum class ImportRouteReplacementPreviewDirection(
    val storageValue: String,
) {
    IN("in"),
    OUT("out"),
}

/** One current-version posting as seen by the preview: which side of the replacement it is. */
enum class ImportRouteReplacementPreviewLegRole {
    /** The single owned, real, active ASSET leg: the fixed side of both approved shapes. */
    OWNED_REAL_ASSET,

    /** The category-side (EXPENSE/INCOME) leg that the replacement rebuilds. */
    COUNTERPART,
}

/**
 * One current-version leg of the transaction being previewed. Amounts stay in integer minor units
 * with the stored currency code and precision; no display-sign flip and no rounding happens here.
 */
data class ImportRouteReplacementPreviewLeg(
    val accountId: AccountId,
    val amountMinor: Long,
    val currencyCode: String,
    val currencyPrecision: Int,
    val role: ImportRouteReplacementPreviewLegRole,
)

/**
 * The single approved target shape the preview can offer. It names the FIXED side only: the user
 * still chooses the missing transfer account (or the original expense for a linked refund), and the
 * commit revalidates every chosen reference against the current catalog.
 */
sealed interface ImportRouteReplacementPreviewOffer {
    /** The route revision kind storage token the future `route_replace` command would append. */
    val routeKindStorage: String

    /**
     * Ordinary asset entry -> complete self-owned transfer. The existing direction-matched leg is
     * fixed: an outbound row keeps its asset account as the FROM leg, an inbound row keeps it as
     * the TO leg. The other endpoint is the user's choice and is absent from the preview.
     */
    data class CompleteOwnTransfer(
        val fixedFromAccountId: AccountId?,
        val fixedToAccountId: AccountId?,
        override val routeKindStorage: String = IMPORT_ROUTE_REPLACEMENT_TRANSFER_ROUTE_KIND,
    ) : ImportRouteReplacementPreviewOffer

    /**
     * Refund-fallback income -> linked refund. The arrival asset account is fixed (the income's own
     * current real asset leg); the original expense is the user's choice and is absent here.
     */
    data class LinkedRefund(
        val destinationAccountId: AccountId,
        override val routeKindStorage: String = IMPORT_ROUTE_REPLACEMENT_REFUND_ROUTE_KIND,
    ) : ImportRouteReplacementPreviewOffer
}

/**
 * The bounded read projection of one offered replacement. Every value is a stored fact read from
 * the same ledger snapshot; the future `route_replace` request freezes [expectedContentHash],
 * [authorizedRouteSequence] and [currentVersionId] (and, after the user acts, the chosen target).
 */
data class ImportRouteReplacementPreview(
    val candidateId: ImportCandidateId,
    val transactionId: TransactionId,
    /** The import candidate kind (`ordinary_flow`, `transfer_flow_missing_leg`, ...). */
    val candidateKind: String,
    /** The trusted D-372 provider format proven by the source's own session item. */
    val providerFormat: String,
    /** The stored import source record id (opaque internal id, no personal data). */
    val sourceId: String,
    /** The latest route revision kind, or `null` when the creation confirmed no route change. */
    val sourceRouteKind: String?,
    /** The current formal version the replacement would append after; the commit CAS binds to it. */
    val currentVersionId: TransactionVersionId,
    /** The immutable source content hash the future request must freeze (`expectedContentHash`). */
    val expectedContentHash: String,
    /** The route sequence the creation confirmation authorized; equal to [latestRouteSequence]. */
    val authorizedRouteSequence: Int,
    /** The latest stored route sequence; must equal [authorizedRouteSequence] to be offered. */
    val latestRouteSequence: Int,
    val direction: ImportRouteReplacementPreviewDirection,
    /** Exactly the two current-version legs, ordered as stored. */
    val legs: List<ImportRouteReplacementPreviewLeg>,
    val offer: ImportRouteReplacementPreviewOffer,
)

/**
 * Why the replacement is definitely NOT offered for this transaction. Every code is a frozen,
 * UI-safe literal: it never carries SQL text, an exception message, an account/merchant name or any
 * personal data, so a composition may hide the entry without leaking the database shape.
 */
enum class ImportRouteReplacementPreviewReason(
    val code: String,
) {
    /** The transaction has no import creation confirmation: it is not import-created. */
    NOT_IMPORT_CREATED("NOT_IMPORT_CREATED"),

    /** The candidate's current status is not `confirmed`. */
    CANDIDATE_NOT_CONFIRMED("CANDIDATE_NOT_CONFIRMED"),

    /** Credit / mixed / repayment funding shapes are outside the approved loose-routing scope. */
    SPECIALISED_FUNDING_SHAPE("SPECIALISED_FUNDING_SHAPE"),

    /** A payment profile row exists: the candidate kind and route shape are not same-sourced. */
    PAYMENT_PROFILE_NOT_ROUTABLE("PAYMENT_PROFILE_NOT_ROUTABLE"),

    /** No intaken session item owns the source's exact `input_ref` + ordinal + source id triple. */
    SESSION_FORMAT_UNVERIFIED("SESSION_FORMAT_UNVERIFIED"),

    /** The own session's format is not one of the approved D-372 provider formats (CMB/CCB). */
    SESSION_FORMAT_NOT_ALLOWED("SESSION_FORMAT_NOT_ALLOWED"),

    /** The transaction is logically voided / not effective. */
    TRANSACTION_NOT_EFFECTIVE("TRANSACTION_NOT_EFFECTIVE"),

    /** The latest route revision is not the one the creation confirmation authorized. */
    LATEST_ROUTE_NOT_CONFIRMED("LATEST_ROUTE_NOT_CONFIRMED"),

    /** The current version does not carry exactly two postings. */
    CURRENT_LEG_COUNT("CURRENT_LEG_COUNT"),

    /** The current version does not carry exactly one owned/real ASSET leg. */
    OWN_REAL_ASSET_LEG_COUNT("OWN_REAL_ASSET_LEG_COUNT"),

    /** The fixed asset leg's current catalog row is inactive. */
    OWN_REAL_ASSET_LEG_INACTIVE("OWN_REAL_ASSET_LEG_INACTIVE"),

    /** The fixed asset leg's current catalog currency disagrees with the posting. */
    OWN_REAL_ASSET_LEG_CURRENCY("OWN_REAL_ASSET_LEG_CURRENCY"),

    /** The two legs are not an ordinary balanced same-currency pair. */
    CURRENT_LEGS_NOT_ORDINARY("CURRENT_LEGS_NOT_ORDINARY"),

    /** The stored direction token is neither `in` nor `out`. */
    DIRECTION_NOT_MAPPED("DIRECTION_NOT_MAPPED"),

    /** The fixed asset leg's sign contradicts the stored direction. */
    DIRECTION_LEG_MISMATCH("DIRECTION_LEG_MISMATCH"),

    /** The latest route kind is not a legal source for the one shape it could be replaced with. */
    SOURCE_ROUTE_KIND("SOURCE_ROUTE_KIND"),

    /** The effective transaction kind is not the legal source kind for the offered shape. */
    SOURCE_TRANSACTION_KIND("SOURCE_TRANSACTION_KIND"),

    /** The transaction already backs an effective refund: it can never become a transfer. */
    REFUND_DEPENDENCY("REFUND_DEPENDENCY"),

    /** The fallback income's fixed arrival leg or direction cannot become a linked refund. */
    REFUND_INCOME_LEG("REFUND_INCOME_LEG"),

    /** The immutable source amount/precision cannot be proven equal to the current arrival leg. */
    SOURCE_AMOUNT_UNPROVABLE("SOURCE_AMOUNT_UNPROVABLE"),
}

/**
 * Why the preview could not be PROVEN either way. These are fail-closed read failures: the caller
 * must hide the entry (an unknown state never renders an available replacement) and may log the
 * code. Like the reasons above, every code is a frozen UI-safe literal.
 */
enum class ImportRouteReplacementPreviewFailure(
    val code: String,
) {
    /** The ledger read itself failed; never rendered as "not offered". */
    LEDGER_READ_UNAVAILABLE("LEDGER_READ_UNAVAILABLE"),

    /** More than one creation confirmation names this transaction: the lineage is ambiguous. */
    CREATION_LINEAGE_UNREADABLE("CREATION_LINEAGE_UNREADABLE"),

    /** The creation confirmation exists, but its lineage/current-version snapshot is unreadable. */
    CURRENT_STATE_UNREADABLE("CURRENT_STATE_UNREADABLE"),

    /** The candidate status history could not be read. */
    CANDIDATE_STATUS_UNREADABLE("CANDIDATE_STATUS_UNREADABLE"),

    /** The ledger has no loadable catalog authority; never treated as an empty catalog. */
    CATALOG_UNAVAILABLE("CATALOG_UNAVAILABLE"),

    /** A stored leg currency code/precision is not a valid currency. */
    CURRENCY_INVALID("CURRENCY_INVALID"),

    /** The ONE effective-refund relation read failed; never treated as "no refunds". */
    REFUND_RELATION_UNAVAILABLE("REFUND_RELATION_UNAVAILABLE"),
}

/** The typed three-way answer of one bounded preview read. */
sealed interface ImportRouteReplacementPreviewResult {
    /** At least one approved shape is offered for this import-created transaction. */
    data class Available(
        val preview: ImportRouteReplacementPreview,
    ) : ImportRouteReplacementPreviewResult

    /** Proven not offered; the code is safe to hide the entry on and to log. */
    data class NotOffered(
        val reason: ImportRouteReplacementPreviewReason,
    ) : ImportRouteReplacementPreviewResult

    /** Could not be proven either way; fail closed and never render the entry. */
    data class InvalidRead(
        val reason: ImportRouteReplacementPreviewFailure,
    ) : ImportRouteReplacementPreviewResult
}

/**
 * The D-372 batch-4 read seam behind the transaction detail. Implementations run ONE bounded,
 * ledger-scoped, read-only snapshot and never allocate ids or write rows. The caller supplies no
 * catalog: eligibility is judged against the persisted catalog inside the same read, exactly as
 * the commit re-reads it inside its write transaction.
 *
 * The host must call this INSIDE an operation lease (the transaction detail's `ledger.probe { }`),
 * never on the main thread and never as composition-time work.
 *
 * A preview failure is a PREVIEW outcome, not a detail-read failure: implementations answer
 * [ImportRouteReplacementPreviewResult.InvalidRead] for an ordinary read failure (never a thrown
 * exception, except a rethrown cancellation), and the host must render the replacement entry as
 * absent while the surrounding detail/history/version read keeps its own result. The three result
 * types are the complete contract: `Available` renders the entry, `NotOffered` and `InvalidRead`
 * both hide it.
 */
fun interface ImportRouteReplacementPreviewReadPort {
    fun preview(
        ledgerId: LedgerId,
        transactionId: TransactionId,
    ): ImportRouteReplacementPreviewResult
}
