package com.unifiedledger.application

import com.unifiedledger.domain.LedgerId
import kotlin.time.Instant

/**
 * D-372 batch 5: whole-session import undo (management delete of one import).
 *
 * The batch is identified by the opaque session handle (`import_session.input_ref`), never by a
 * file name or a content hash. Its members are the formal transactions this session actually
 * created. Membership is the union of two evidence edges, both scoped to this handle:
 *
 *  - a persisted session item whose disposition is `intaken` and whose own source claim agrees
 *    with the source row (same session handle, physical ordinal and intake request), and
 *  - a source row of this session whose intake receipt is authoritative (accepted and naming
 *    that very source). This is the edge the batch-5 session-recovery projection restores from:
 *    a source and its receipt can survive a process crash that never flushed the session item,
 *    and that row is still a formal member of this session.
 *
 * Cross-session claims are never folded in: an item pointing at another session's source, a
 * foreign item pointing at this session's source, a duplicate claim, or an item whose ordinal or
 * intake request disagrees with its source is a claim conflict. Nor is an unprovable row dropped:
 * a source that may hold a formal member but has neither a matching intaken item nor an
 * authoritative receipt, and a confirmed member whose current version or effective state cannot
 * be read, stay in the precheck as a block. Either way the whole batch is a zero-write rejection,
 * never a half undo. Rejected, failed or still-pending rows contribute no member.
 *
 * Authorization is frozen twice: the caller first reads [ImportSessionUndoPreviewPort], then sends
 * the exact member snapshot back through [ImportSessionUndoCommitPort]. Preview reads its member
 * and dependency snapshot in one SQLDelight transaction; commit claims the request and re-reads
 * the same snapshot inside its write transaction, compares member for member (candidate,
 * transaction, initial version, authorizing route sequence and void sequence) and then appends
 * every void fact plus receipt. Any member that fails the snapshot comparison or a dependency
 * probe rolls the whole batch back, and a request that authorizes zero members writes nothing.
 *
 * Every member's initial basis is the import's own creation lineage: formal version 1 plus the
 * route sequence frozen on the creation confirmation's decision snapshot (0 when the legacy
 * no-route shape stored no revision). A later formal version, a later route revision, any
 * annotation revision, an existing void fact (void or restored), a pending conflicting void claim,
 * an active evidence/reconciliation fact, a reconciliation row a human already dispositioned, or
 * an external effective refund is a dependency and blocks the batch. A freshly-created `PENDING`
 * reconciliation row with no evidence link and no later disposition is not a dependency.
 */
const val IMPORT_SESSION_UNDO_COMMAND_KIND: String = "session_undo"

/** Fixed void reason of every member: the existing mis-entered code plus one stable note. */
const val IMPORT_SESSION_UNDO_REASON_CODE: String = "mis_entered"
const val IMPORT_SESSION_UNDO_REASON_NOTE: String = "撤销错误导入"

/**
 * One formally created member of the session, as frozen for authorization.
 *
 * [authorizedRouteSequence] is the route revision the creation confirmation consumed (0 for the
 * legacy no-route shape); [voidSequence] is the void/restore fact depth observed at preview time
 * and must stay 0 for an undo to be admissible.
 */
data class ImportSessionUndoMember(
    val candidateId: String,
    val transactionId: String,
    val initialVersionId: String?,
    val authorizedRouteSequence: Long,
    val voidSequence: Long,
)

/** One reason the whole batch cannot be undone; the preview reports every reason it finds. */
enum class ImportSessionUndoBlockKind {
    /** The confirmation exists but the import's own creation version 1 cannot be read. */
    MEMBER_NOT_CREATED,
    LATER_VERSION,
    ROUTE_SEQUENCE_CHANGED,
    ANNOTATION_ADDED,

    /** A void fact already exists, or a void/restore fact history was already used. */
    ALREADY_VOIDED,

    /**
     * A source that could hold a formal member of this session has no authoritative intake proof
     * (no matching intaken item and no accepted receipt naming that source). The member set cannot
     * be proven complete, so the batch must not be undone.
     */
    MEMBER_EVIDENCE_UNPROVEN,

    /**
     * A confirmed member's formal state cannot be read (missing transaction, current version or
     * effective-state row), so its frozen snapshot cannot be compared safely.
     */
    MEMBER_STATE_INCOMPLETE,

    /**
     * 该成员的交易类型无法通过恢复门（[com.unifiedledger.domain.isP705RestoreSupportedKind]）：
     * 作废后无法从回收站恢复，会成为不可逆的单向操作，因此整批阻断。
     */
    MEMBER_KIND_NOT_RESTORABLE,

    /**
     * The stored item claim disagrees with the source, several claims target one source, a foreign
     * session claims this session's source, or an existing void request already claims a member.
     */
    MEMBER_CLAIM_CONFLICT,

    RECONCILIATION_DEPENDENCY,
    EXTERNAL_REFUND_DEPENDENCY,
    REFUND_DEPENDENCY_UNAVAILABLE,
}

data class ImportSessionUndoBlock(
    val kind: ImportSessionUndoBlockKind,
    val candidateId: String? = null,
    val transactionId: String? = null,
)

/**
 * The authorized undo request. [members] is the exact snapshot the preview returned; a scheduler
 * that adds, drops or edits one member is a stale authorization, never a broader batch.
 */
data class ImportSessionUndoRequest(
    val ledgerId: LedgerId,
    val requestId: RequestId,
    val inputRef: String,
    val members: List<ImportSessionUndoMember>,
    val confirmation: ExplicitManualSave,
)

/** Replay receipt of an accepted undo: the request, every voided transaction and its audit time. */
data class ImportSessionUndoReceipt(
    val requestId: RequestId,
    val voidedTransactionIds: List<String>,
    val createdAt: Instant,
)

/** Fresh identity material of one member void fact, allocated only after every gate passed. */
data class ImportSessionUndoVoidIds(
    val memberRequestId: RequestId,
    val confirmationId: ConfirmationId,
    val factId: String,
)

fun interface ImportSessionUndoIdSource {
    fun next(count: Int): List<ImportSessionUndoVoidIds>
}

/**
 * Read-only preview of one session. The result carries the exact member snapshot and its stable
 * fingerprint; a caller that sends any other snapshot back is rejected rather than widened.
 */
sealed interface ImportSessionUndoPreviewResult {
    data class Available(
        val scopeId: String,
        val fingerprint: String,
        val members: List<ImportSessionUndoMember>,
        val blocks: List<ImportSessionUndoBlock>,
    ) : ImportSessionUndoPreviewResult

    data class SessionNotFound(
        val ledgerId: LedgerId,
        val inputRef: String,
    ) : ImportSessionUndoPreviewResult

    data object NothingToUndo : ImportSessionUndoPreviewResult
}

/** Typed outcome of an undo attempt; no failure arm writes anything. */
sealed interface ImportSessionUndoResult {
    data class Created(
        val receipt: ImportSessionUndoReceipt,
    ) : ImportSessionUndoResult

    data class NoChange(
        val receipt: ImportSessionUndoReceipt,
    ) : ImportSessionUndoResult

    data class Rejected(
        val code: ImportSessionUndoRejectionCode,
        val blocks: List<ImportSessionUndoBlock> = emptyList(),
    ) : ImportSessionUndoResult

    data class RequestIdentityConflict(
        val ledgerId: LedgerId,
        val requestId: RequestId,
    ) : ImportSessionUndoResult
}

enum class ImportSessionUndoRejectionCode {
    SESSION_NOT_FOUND,
    NOTHING_TO_UNDO,
    MEMBER_SET_CHANGED,
    BLOCKED_BY_DEPENDENCIES,

    /** A guard or uniqueness failure rolled the whole transaction back; the request is retryable. */
    CONSTRAINT_VIOLATION,
}

/**
 * The seam to the batch 3 unified refund relation, asked once for the whole member set.
 *
 * Batch 3's `SqlDelightEffectiveRefunds.linkedRefundsForLedger(ledgerId)` is the one ledger-wide
 * read of `selectEffectiveRefundLinks`; the adapter must call it once per undo attempt and then
 * project the requested originals, never run one relation read per member. This batch deliberately
 * does not own a refund predicate, so the adapter in the data layer supplies it.
 *
 * [Known] must carry one entry for every requested original (an empty list means that original has
 * no effective linked refund). A map that omits a requested original cannot prove its dependency,
 * so the store treats it as [Unavailable], never as "no refund".
 *
 * The default is fail-closed ([Unavailable]), so an unwired construction blocks the batch instead
 * of assuming no external refund exists. The store also maps a thrown reader exception to
 * [Unavailable] for the same reason.
 *
 * Adapter signature and opinion for the batch 3 wiring (ledger-data, where `linkedRefundsForLedger`
 * is `internal` and the malformed-original set is available):
 *
 * ```kotlin
 * fun sessionUndoRefundDependencyReader(
 *     refunds: SqlDelightEffectiveRefunds,
 * ): ImportSessionUndoRefundDependencyReader =
 *     ImportSessionUndoRefundDependencyReader { ledgerId, originals ->
 *         when (val read = refunds.linkedRefundsForLedger(ledgerId)) {
 *             is EffectiveRefundLedgerLinksResult.Rejected -> ImportSessionUndoRefundDependency.Unavailable
 *             is EffectiveRefundLedgerLinksResult.Loaded ->
 *                 if (read.malformedOriginals.any { it.value in originals }) {
 *                     ImportSessionUndoRefundDependency.Unavailable
 *                 } else {
 *                     ImportSessionUndoRefundDependency.Known(
 *                         originals.associateWith { original ->
 *                             read.linksByOriginal[TransactionId(original)].orEmpty()
 *                                 .map { it.refundTransactionId.value }
 *                         },
 *                     )
 *                 }
 *         }
 *     }
 * ```
 *
 * Keeping the seam at the application layer (a set in, a per-original map out) keeps the batch-3
 * predicate and its typed malformed-link rejection in its owner, while this batch only consumes
 * the identity of effective refunds. The adapter belongs next to `SqlDelightEffectiveRefunds`;
 * don't add a per-member fallback loop here.
 */
sealed interface ImportSessionUndoRefundDependency {
    data class Known(
        val refundTransactionIdsByOriginal: Map<String, List<String>>,
    ) : ImportSessionUndoRefundDependency

    data object Unavailable : ImportSessionUndoRefundDependency
}

fun interface ImportSessionUndoRefundDependencyReader {
    fun effectiveRefundTransactionIds(
        ledgerId: LedgerId,
        originalTransactionIds: Set<String>,
    ): ImportSessionUndoRefundDependency
}

fun interface ImportSessionUndoPreviewPort {
    fun preview(
        ledgerId: LedgerId,
        inputRef: String,
    ): ImportSessionUndoPreviewResult
}

fun interface ImportSessionUndoCommitPort {
    fun commitOnce(
        request: ImportSessionUndoRequest,
        allocateVoidIds: (Int) -> List<ImportSessionUndoVoidIds>,
    ): ImportSessionUndoResult
}

/**
 * Stable fingerprint of the authorized batch: scope (session handle) plus each member's
 * candidate id, transaction id, initial version, authorizing route sequence and void snapshot,
 * in a deterministic order. It contains no request id and no mutable state, so an equivalent
 * replay reproduces it while any changed member changes it.
 */
fun importSessionUndoFingerprint(
    inputRef: String,
    members: List<ImportSessionUndoMember>,
): String {
    val ordered = members.sortedWith(compareBy({ it.candidateId }, { it.transactionId }))
    val canonical =
        buildString {
            append("{\"scope\":")
            append(jcsString(inputRef))
            append(",\"members\":[")
            ordered.forEachIndexed { index, member ->
                if (index > 0) append(',')
                append("{\"candidate_id\":")
                append(jcsString(member.candidateId))
                append(",\"transaction_id\":")
                append(jcsString(member.transactionId))
                append(",\"initial_version_id\":")
                append(member.initialVersionId?.let(::jcsString) ?: "null")
                append(",\"authorized_route_sequence\":")
                append(member.authorizedRouteSequence)
                append(",\"void_sequence\":")
                append(member.voidSequence)
                append('}')
            }
            append("]}")
        }
    return "sha256:" + Sha256.digestHex(canonical.encodeToByteArray())
}

/** Reads the authoritative member snapshot and all dependency blocks of one session. */
class PreviewImportSessionUndo(
    private val port: ImportSessionUndoPreviewPort,
) {
    fun execute(
        ledgerId: LedgerId,
        inputRef: String,
    ): ImportSessionUndoPreviewResult = port.preview(ledgerId, inputRef)
}

/**
 * Commits one authorized batch. The id source is consulted only after every gate passed inside
 * the write transaction, so a rejected or replayed request consumes no formal id.
 */
class ExecuteImportSessionUndo(
    private val commitPort: ImportSessionUndoCommitPort,
    private val idSource: ImportSessionUndoIdSource,
) {
    fun execute(request: ImportSessionUndoRequest): ImportSessionUndoResult = commitPort.commitOnce(request) { count -> idSource.next(count) }
}
