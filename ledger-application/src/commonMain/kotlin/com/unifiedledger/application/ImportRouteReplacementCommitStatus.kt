package com.unifiedledger.application

import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionVersionId
import kotlin.coroutines.cancellation.CancellationException

/**
 * D-372 batch 4: the STANDALONE, READ-ONLY commit-status resolver of the `route_replace` command.
 *
 * It answers exactly one question about an explicit confirmation whose result was lost: "did the
 * ONE request id I already froze land, and with the snapshot I froze?" It is deliberately not the
 * correction/void/restore resolver and not the manual-refund one — those read their own tables and
 * compare their own snapshot families, so borrowing either would answer a different question. It is
 * also NOT a commit path: this resolver never calls the commit port, never replays an equivalent
 * request, never mints or swaps a request id, and never retries. A lost commit stays lost until the
 * user explicitly asks for the read-only check again.
 *
 * [ImportRouteReplacementCommitStatusReadPort.find] checks the shared command key and its route
 * replacement binding in one database snapshot. An unoccupied key yields [Absent]. An occupied key
 * requires a complete, equivalent route replacement binding to prove the historical receipt.
 *
 * There is no expiry and no time-to-live anywhere in this family: `import_command_request` has no
 * time bound and no code path in the module expires it, so a committed command stays resolvable for
 * the ledger's lifetime. [Absent] therefore means "not committed (or rolled back)", never
 * "expired", and must never be presented as a failure or as a reason to submit again.
 *
 * Read failure is [Unavailable], never a domain rejection and never [Absent]: an unreadable store
 * must not be claimed as "no row".
 *
 * [is_effective]: the resolver does NOT judge whether the transaction is still effective/voided.
 * The receipt is the historical outcome of the command; the caller's success read-back re-reads the
 * live detail/effective surface under its own lease. Widening this resolver would make "my command
 * landed" and "the transaction is currently effective" two different answers under one type.
 */
sealed interface ImportRouteReplacementCommitResolution {
    /** The frozen request landed: the stored binding matches it and carries the original receipt. */
    data class MatchingReceipt(
        val receipt: ImportRouteReplacementReceipt,
    ) : ImportRouteReplacementCommitResolution

    /** The request id exists under a DIFFERENT frozen snapshot: a stable, terminal conflict. */
    data object SnapshotConflict : ImportRouteReplacementCommitResolution

    /** The frozen ledger and request id have no shared command row at the time of the read. */
    data object Absent : ImportRouteReplacementCommitResolution

    /** The read itself failed. Still unknown, re-checkable; never rendered as "not committed". */
    data object Unavailable : ImportRouteReplacementCommitResolution
}

/**
 * The read-only projection of ONE `selectRouteReplacementBinding` row. Every value is a stored
 * column, and every field is nullable on purpose: `import_command_item`'s columns really are
 * nullable in the frozen schema (a `session_confirm` item leaves them NULL), so the projection
 * mirrors the storage instead of asserting a shape the row may not have. A null column that the
 * equivalence rule needs is answered as "not equivalent" — never guessed.
 *
 * The adapter maps the generated row into this shape so [importRouteReplacementBindingIsEquivalent]
 * is a pure function a JVM test can pin without a database.
 */
data class ImportRouteReplacementCommitBinding(
    val commandKind: String?,
    val scopeId: String?,
    val requestFingerprint: String?,
    val candidateId: String?,
    val transactionId: String?,
    /** The transaction the SAME candidate's import confirmation created; must equal [transactionId]. */
    val createdTransactionId: String?,
    val expectedRouteSequence: Int?,
    val expectedContentHash: String?,
    val expectedCurrentVersionId: String?,
    val resultKind: String?,
    val routeSequence: Int?,
    val routeKind: String?,
    val routeCategoryId: String?,
    val routeFundingAccountId: String?,
    val routeFromAccountId: String?,
    val routeToAccountId: String?,
    val routeOriginalTransactionId: String?,
    /** The version the command appended (matched to `expected version_number + 1` by the query). */
    val replacementVersionId: String?,
)

/** A shared command key exists. Its binding is null when it cannot prove a route replacement. */
data class OccupiedImportCommand(
    val binding: ImportRouteReplacementCommitBinding?,
)

/** Returns null only for an unoccupied command key. Storage failures propagate to the resolver. */
fun interface ImportRouteReplacementCommitStatusReadPort {
    fun find(
        ledgerId: LedgerId,
        requestId: ImportRequestId,
    ): OccupiedImportCommand?
}

/**
 * D-372 batch 4: the standalone read-only status check of a lost `route_replace` commit.
 *
 * The caller passes the RETAINED request it froze at confirm time (never a re-derivation from a
 * live screen), so the answer is about the snapshot that was actually submitted. The request itself
 * carries the ledger and the request identity: the resolver derives both from
 * [ImportRouteReplacementRequest.identity] and never takes a second, possibly divergent, pair of
 * arguments. The resolution family is the one the other four command owners use, so the host's
 * manual re-check discipline (`Absent`/`Unavailable` keep the pending marker, no automatic retry, no
 * id swap) is shared.
 */
class ResolveImportRouteReplacementCommitStatus(
    private val readPort: ImportRouteReplacementCommitStatusReadPort,
) {
    fun resolve(retainedRequest: ImportRouteReplacementRequest): ImportRouteReplacementCommitResolution {
        val command =
            try {
                readPort.find(retainedRequest.identity.ledgerId, retainedRequest.identity.requestId)
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                return ImportRouteReplacementCommitResolution.Unavailable
            }
        if (command == null) return ImportRouteReplacementCommitResolution.Absent
        val binding = command.binding ?: return ImportRouteReplacementCommitResolution.SnapshotConflict
        if (!importRouteReplacementBindingIsEquivalent(retainedRequest, binding)) {
            return ImportRouteReplacementCommitResolution.SnapshotConflict
        }
        val receipt =
            importRouteReplacementReceiptFromBinding(retainedRequest, binding)
                ?: return ImportRouteReplacementCommitResolution.SnapshotConflict
        return ImportRouteReplacementCommitResolution.MatchingReceipt(receipt)
    }
}

/**
 * Column-for-column equivalence of the stored binding against the frozen request. It restates the
 * commit owner's own replay predicate in ONE place so the resolver and any future reader cannot
 * drift on which columns prove the same command:
 *
 * `route_replace` kind, the candidate scope, the deterministic request fingerprint, the frozen item
 * candidate, the creating confirmation's OWN transaction, the expected route sequence/content
 * hash/current version, the `accepted` item result, the revision appended exactly after the expected
 * sequence with the target's own route kind, no route category (the route revision never stores
 * one), and the target's account/original columns.
 */
fun importRouteReplacementBindingIsEquivalent(
    request: ImportRouteReplacementRequest,
    binding: ImportRouteReplacementCommitBinding,
): Boolean {
    if (request.expectedLatestRouteSequence < 0 || request.expectedLatestRouteSequence == Int.MAX_VALUE) return false
    val expectedSequence = binding.expectedRouteSequence ?: return false
    val routeSequence = binding.routeSequence ?: return false
    if (binding.commandKind != ROUTE_REPLACE_COMMAND_KIND) return false
    if (binding.scopeId != request.candidateId.value) return false
    if (binding.candidateId != request.candidateId.value) return false
    if (binding.requestFingerprint != importRouteReplacementFingerprint(request)) return false
    if (binding.createdTransactionId == null || binding.createdTransactionId != binding.transactionId) return false
    if (expectedSequence != request.expectedLatestRouteSequence) return false
    if (binding.expectedContentHash != request.expectedContentHash) return false
    if (binding.expectedCurrentVersionId != request.expectedCurrentVersionId.value) return false
    if (binding.resultKind != ACCEPTED_RESULT_KIND) return false
    if (routeSequence != request.expectedLatestRouteSequence + 1) return false
    if (binding.routeKind != request.target.routeKindStorage) return false
    if (binding.routeCategoryId != null) return false
    return when (val target = request.target) {
        is ImportRouteReplacementTarget.CompleteOwnTransfer ->
            binding.routeFundingAccountId == null &&
                binding.routeFromAccountId == target.fromAccountId.value &&
                binding.routeToAccountId == target.toAccountId.value &&
                binding.routeOriginalTransactionId == null
        is ImportRouteReplacementTarget.LinkedRefund ->
            binding.routeFundingAccountId == target.destinationAccountId.value &&
                binding.routeFromAccountId == null &&
                binding.routeToAccountId == null &&
                binding.routeOriginalTransactionId == target.originalTransactionId.value
    }
}

/**
 * The receipt of a landed command, reconstructed from the binding. `null` when a column the receipt
 * needs is absent (a half binding), so the caller answers the typed conflict instead of inventing
 * ids. The request id and candidate id come from the retained request — they are the identity the
 * user confirmed; the transaction/version/route come from the stored binding.
 */
fun importRouteReplacementReceiptFromBinding(
    request: ImportRouteReplacementRequest,
    binding: ImportRouteReplacementCommitBinding,
): ImportRouteReplacementReceipt? {
    val routeSequence = binding.routeSequence ?: return null
    val routeKind = binding.routeKind ?: return null
    val transactionId = binding.transactionId ?: return null
    val versionId = binding.replacementVersionId ?: return null
    if (transactionId.isEmpty() || versionId.isEmpty()) return null
    return ImportRouteReplacementReceipt(
        requestId = request.identity.requestId,
        candidateId = request.candidateId,
        transactionId = TransactionId(transactionId),
        versionId = TransactionVersionId(versionId),
        routeSequence = routeSequence,
        routeKindStorage = routeKind,
    )
}

/** The frozen `import_command_request.kind` of this command (the schema CHECK member). */
internal const val ROUTE_REPLACE_COMMAND_KIND: String = "route_replace"

/** The frozen `import_command_item_result.result_kind` of an accepted command. */
internal const val ACCEPTED_RESULT_KIND: String = "accepted"
