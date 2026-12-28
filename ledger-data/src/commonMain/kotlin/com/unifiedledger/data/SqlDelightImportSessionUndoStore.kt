package com.unifiedledger.data

import com.unifiedledger.application.IMPORT_SESSION_UNDO_COMMAND_KIND
import com.unifiedledger.application.IMPORT_SESSION_UNDO_REASON_CODE
import com.unifiedledger.application.IMPORT_SESSION_UNDO_REASON_NOTE
import com.unifiedledger.application.ImportSessionUndoBlock
import com.unifiedledger.application.ImportSessionUndoBlockKind
import com.unifiedledger.application.ImportSessionUndoCommitPort
import com.unifiedledger.application.ImportSessionUndoMember
import com.unifiedledger.application.ImportSessionUndoPreviewPort
import com.unifiedledger.application.ImportSessionUndoPreviewResult
import com.unifiedledger.application.ImportSessionUndoReceipt
import com.unifiedledger.application.ImportSessionUndoRefundDependency
import com.unifiedledger.application.ImportSessionUndoRefundDependencyReader
import com.unifiedledger.application.ImportSessionUndoRejectionCode
import com.unifiedledger.application.ImportSessionUndoRequest
import com.unifiedledger.application.ImportSessionUndoResult
import com.unifiedledger.application.ImportSessionUndoVoidIds
import com.unifiedledger.application.LedgerClock
import com.unifiedledger.application.importSessionUndoFingerprint
import com.unifiedledger.application.recurringBillToday
import com.unifiedledger.application.releaseRecurringBillOccurrenceLink
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.domain.isP705RestoreSupportedKind
import kotlin.time.Instant

/**
 * D-372 batch 5 whole-session undo data path.
 *
 * Preview and commit share the same set-based evidence reads. Preview wraps them in one SQLDelight
 * snapshot, and commit claims the command request first and then re-reads that snapshot inside the
 * write transaction, so a late member, version, route or dependency change is rejected instead of
 * being half applied.
 *
 * Membership is the union of two session-scoped evidence edges: a stored `intaken` session item
 * whose claim agrees with its source row, and a source row of this handle whose intake receipt is
 * accepted and names that very source (the row the batch-5 session-recovery projection restores
 * when a crash never flushed the item). Every source row of the session is read through LEFT JOINs
 * so a confirmed member whose transaction/current version/effective state is unreadable still
 * appears and blocks, and every item claim is read even when its source is missing or belongs to
 * another session. Unprovable or conflicting rows therefore reject the whole batch with a block
 * instead of being silently omitted; nothing is written for a blocked or zero-member request.
 * A member whose stored kind the P7-05 restore gate can never admit also blocks the batch: the
 * undo's only way back is the recycle-bin restore, so voiding such a row would be a one-way loss.
 *
 * The whole command then appends every member's void request/fact/receipt plus the command items,
 * results and receipt inside the same transaction. A rejected member throws out of the transaction,
 * so the claim, items, void facts and receipts all roll back together.
 */
class SqlDelightImportSessionUndoStore(
    private val database: LedgerDatabase,
    private val refundDependencyReader: ImportSessionUndoRefundDependencyReader = failClosedImportSessionUndoRefundDependency,
    private val clock: LedgerClock,
) : ImportSessionUndoPreviewPort,
    ImportSessionUndoCommitPort {
    override fun preview(
        ledgerId: LedgerId,
        inputRef: String,
    ): ImportSessionUndoPreviewResult =
        // One read transaction: the header, the member evidence and every dependency fact come
        // from a single snapshot, so a concurrent write can never leave the preview describing a
        // session whose parts disagree.
        database.transactionWithResult(noEnclosing = true) {
            if (!sessionExists(ledgerId.value, inputRef)) {
                return@transactionWithResult ImportSessionUndoPreviewResult.SessionNotFound(ledgerId, inputRef)
            }
            val snapshot = loadSnapshot(ledgerId.value, inputRef)
            val precheck = evaluate(ledgerId, inputRef, snapshot)
            if (snapshot.evidenceRows.isEmpty() && snapshot.itemClaims.isEmpty()) {
                return@transactionWithResult ImportSessionUndoPreviewResult.NothingToUndo
            }
            if (precheck.members.isEmpty() && precheck.blocks.isEmpty()) {
                return@transactionWithResult ImportSessionUndoPreviewResult.NothingToUndo
            }
            ImportSessionUndoPreviewResult.Available(
                scopeId = inputRef,
                fingerprint = importSessionUndoFingerprint(inputRef, precheck.members),
                members = precheck.members,
                blocks = precheck.blocks,
            )
        }

    override fun commitOnce(
        request: ImportSessionUndoRequest,
        allocateVoidIds: (Int) -> List<ImportSessionUndoVoidIds>,
    ): ImportSessionUndoResult =
        try {
            database.transactionWithResult {
                commitInTransaction(request, allocateVoidIds)
            }
        } catch (failure: ImportSessionUndoFailure) {
            failure.result
        } catch (failure: Exception) {
            if (isSqliteConstraintFailure(failure) || isVoidGuardFailure(failure)) {
                ImportSessionUndoResult.Rejected(ImportSessionUndoRejectionCode.CONSTRAINT_VIOLATION)
            } else {
                throw failure
            }
        }

    private fun commitInTransaction(
        request: ImportSessionUndoRequest,
        allocateVoidIds: (Int) -> List<ImportSessionUndoVoidIds>,
    ): ImportSessionUndoResult {
        val ordered = orderedMembers(request.members)
        if (!sessionExists(request.ledgerId.value, request.inputRef)) {
            return ImportSessionUndoResult.Rejected(ImportSessionUndoRejectionCode.SESSION_NOT_FOUND)
        }
        // A zero-member authorization writes nothing: no command claim, no receipt. If the session
        // cannot prove completeness, the evidence block is the reason instead of a silent no-op.
        if (ordered.isEmpty()) {
            val precheck = evaluate(request.ledgerId, request.inputRef, loadSnapshot(request.ledgerId.value, request.inputRef))
            return when {
                precheck.blocks.isNotEmpty() ->
                    ImportSessionUndoResult.Rejected(
                        ImportSessionUndoRejectionCode.BLOCKED_BY_DEPENDENCIES,
                        precheck.blocks,
                    )
                precheck.members.isNotEmpty() ->
                    ImportSessionUndoResult.Rejected(ImportSessionUndoRejectionCode.MEMBER_SET_CHANGED)
                else -> ImportSessionUndoResult.Rejected(ImportSessionUndoRejectionCode.NOTHING_TO_UNDO)
            }
        }

        val fingerprint = importSessionUndoFingerprint(request.inputRef, ordered)
        val createdAt = clock.now()
        database.importSessionUndoQueries.claimImportSessionUndoCommandRequest(
            ledger_id = request.ledgerId.value,
            request_id = request.requestId.value,
            scope_id = request.inputRef,
            request_fingerprint = fingerprint,
            created_at = createdAt.toString(),
        )
        if (database.ledgerQueries.lastStatementChangedRowCount().executeAsOne() != 1L) {
            return replayOrConflict(request, ordered, fingerprint)
        }

        // Re-lock and re-enumerate inside the write transaction: the claim above holds the write
        // lock, so every read below is the authorized state the void facts are appended against.
        val precheck = evaluate(request.ledgerId, request.inputRef, loadSnapshot(request.ledgerId.value, request.inputRef))
        if (precheck.blocks.isNotEmpty()) {
            throw ImportSessionUndoFailure(
                ImportSessionUndoResult.Rejected(
                    ImportSessionUndoRejectionCode.BLOCKED_BY_DEPENDENCIES,
                    precheck.blocks,
                ),
            )
        }
        if (precheck.members != ordered) {
            throw ImportSessionUndoFailure(
                ImportSessionUndoResult.Rejected(ImportSessionUndoRejectionCode.MEMBER_SET_CHANGED),
            )
        }
        if (precheck.members.isEmpty()) {
            throw ImportSessionUndoFailure(
                ImportSessionUndoResult.Rejected(ImportSessionUndoRejectionCode.NOTHING_TO_UNDO),
            )
        }

        val actual = precheck.members
        val voidIds = allocateVoidIds(actual.size)
        if (voidIds.size != actual.size || voidIds.toSet().size != voidIds.size) {
            throw ImportSessionUndoFailure(
                ImportSessionUndoResult.Rejected(ImportSessionUndoRejectionCode.CONSTRAINT_VIOLATION),
            )
        }

        actual.forEachIndexed { index, member ->
            database.importSessionUndoQueries.insertImportSessionUndoCommandItem(
                ledger_id = request.ledgerId.value,
                request_id = request.requestId.value,
                item_index = index.toLong(),
                member_request_id = voidIds[index].memberRequestId.value,
                candidate_id = member.candidateId,
                transaction_id = member.transactionId,
                expected_route_sequence = member.authorizedRouteSequence,
                expected_current_version_id = member.initialVersionId,
                expected_void_sequence = member.voidSequence,
            )
        }

        val recurringBillStore = SqlDelightRecurringBillStore(database)
        val recurringToday = recurringBillToday(clock)
        actual.forEachIndexed { index, member ->
            val ids = voidIds[index]
            database.ledgerQueries.claimTransactionVoidRequest(
                ledger_id = request.ledgerId.value,
                request_id = ids.memberRequestId.value,
                transaction_id = member.transactionId,
                fact_kind = "void",
                reason_code = IMPORT_SESSION_UNDO_REASON_CODE,
                reason_note = IMPORT_SESSION_UNDO_REASON_NOTE,
                confirmation_marker = EXPLICIT_MANUAL_SAVE_MARKER,
            )
            if (database.ledgerQueries.lastStatementChangedRowCount().executeAsOne() != 1L) {
                throw ImportSessionUndoFailure(
                    ImportSessionUndoResult.Rejected(ImportSessionUndoRejectionCode.CONSTRAINT_VIOLATION),
                )
            }
            database.ledgerQueries.insertTransactionVoidFact(
                ledger_id = request.ledgerId.value,
                transaction_id = member.transactionId,
                sequence = 1L,
                fact_id = ids.factId,
                fact_kind = "void",
                reason_code = IMPORT_SESSION_UNDO_REASON_CODE,
                reason_note = IMPORT_SESSION_UNDO_REASON_NOTE,
                request_id = ids.memberRequestId.value,
                confirmation_id = ids.confirmationId.value,
                created_at = createdAt.toString(),
            )
            database.ledgerQueries.insertTransactionVoidReceipt(
                ledger_id = request.ledgerId.value,
                request_id = ids.memberRequestId.value,
                confirmation_id = ids.confirmationId.value,
                transaction_id = member.transactionId,
                fact_id = ids.factId,
                fact_kind = "void",
            )
            database.importSessionUndoQueries.insertImportSessionUndoItemResult(
                ledger_id = request.ledgerId.value,
                request_id = request.requestId.value,
                item_index = index.toLong(),
                member_receipt_request_id = ids.memberRequestId.value,
                transaction_id = member.transactionId,
            )
            // B14 F02/F01: undoing an import-confirmed member releases its recurring bill
            // link and COMMITTED occurrence claim in this same transaction and returns the
            // occurrence to manual review (history and revoked link rows stay).
            val recurringLink =
                recurringBillStore.loadActiveLinkForTransaction(
                    request.ledgerId,
                    TransactionId(member.transactionId),
                )
            if (recurringLink != null) {
                val occurrence =
                    recurringBillStore.loadOccurrenceByKeyValue(
                        recurringLink.ledgerId,
                        recurringLink.planId,
                        recurringLink.occurrenceKey,
                    )
                if (occurrence != null) {
                    releaseRecurringBillOccurrenceLink(
                        store = recurringBillStore,
                        link = recurringLink,
                        occurrence = occurrence,
                        releasedAt = createdAt,
                        today = recurringToday,
                    )
                } else {
                    check(recurringBillStore.revokeLink(recurringLink.ledgerId, recurringLink.linkId, createdAt)) {
                        "Recurring bill link missing during import session undo"
                    }
                }
            }
            // B14 F01: every candidate bound to this voided member transaction (PENDING review
            // candidates as well as an ACCEPTED candidate) is demoted to STALE, decided_at = now and
            // detached from the voided transaction; the audit rows stay but no longer block
            // reimport/relink or auto-post readiness. The released link's accepted candidate was
            // already demoted by the shared release helper above.
            recurringBillStore.staleRecurringBillMatchCandidatesForTransaction(
                ledgerId = request.ledgerId,
                transactionId = TransactionId(member.transactionId),
                decidedAt = createdAt,
            )
        }

        database.importSessionUndoQueries.insertImportSessionUndoCommandReceipt(
            ledger_id = request.ledgerId.value,
            request_id = request.requestId.value,
            created_at = createdAt.toString(),
        )
        return ImportSessionUndoResult.Created(
            ImportSessionUndoReceipt(
                requestId = request.requestId,
                voidedTransactionIds = actual.map { it.transactionId },
                createdAt = createdAt,
            ),
        )
    }

    private fun replayOrConflict(
        request: ImportSessionUndoRequest,
        ordered: List<ImportSessionUndoMember>,
        fingerprint: String,
    ): ImportSessionUndoResult {
        val stored =
            database.importSessionUndoQueries
                .selectImportSessionUndoCommandRequest(request.ledgerId.value, request.requestId.value)
                .executeAsOneOrNull()
                ?: return conflict(request)
        if (
            stored.kind != IMPORT_SESSION_UNDO_COMMAND_KIND ||
            stored.scope_id != request.inputRef ||
            stored.request_fingerprint != fingerprint
        ) {
            return conflict(request)
        }
        val storedItems =
            database.importSessionUndoQueries
                .selectImportSessionUndoCommandItems(request.ledgerId.value, request.requestId.value)
                .executeAsList()
        if (storedItems.size != ordered.size || !storedItemsMatch(storedItems, ordered)) {
            return conflict(request)
        }
        val receipt =
            database.importSessionUndoQueries
                .selectImportSessionUndoCommandReceipt(request.ledgerId.value, request.requestId.value)
                .executeAsOneOrNull()
                ?: return conflict(request)
        val results =
            database.importSessionUndoQueries
                .selectImportSessionUndoItemResults(request.ledgerId.value, request.requestId.value)
                .executeAsList()
        return ImportSessionUndoResult.NoChange(
            ImportSessionUndoReceipt(
                requestId = request.requestId,
                voidedTransactionIds = results.mapNotNull { it.transaction_id },
                createdAt = Instant.parse(receipt.created_at),
            ),
        )
    }

    private fun storedItemsMatch(
        stored: List<com.unifiedledger.data.db.SelectImportSessionUndoCommandItems>,
        ordered: List<ImportSessionUndoMember>,
    ): Boolean =
        stored.withIndex().all { (index, item) ->
            val member = ordered[index]
            item.candidate_id == member.candidateId &&
                item.transaction_id == member.transactionId &&
                (item.expected_route_sequence ?: 0L) == member.authorizedRouteSequence &&
                item.expected_current_version_id == member.initialVersionId &&
                (item.expected_void_sequence ?: 0L) == member.voidSequence
        }

    /**
     * Classifies the complete evidence snapshot into the authorized member list and every block.
     * Membership requires a formal creation confirmation plus either a matching `intaken` item or
     * an authoritative receipt; the two paths that make a row unprovable still add the member and
     * a block, so a caller can never mistake a damaged session for a smaller clean one.
     */
    private fun evaluate(
        ledgerId: LedgerId,
        inputRef: String,
        snapshot: SessionSnapshot,
    ): Precheck {
        val blocks = mutableListOf<ImportSessionUndoBlock>()
        val evidenceBySource = snapshot.evidenceRows.associateBy { it.source_id }

        // One source claimed by two items, or by an item of another session, is not ours to undo.
        snapshot.itemClaims
            .mapNotNull { claim -> claim.item_source_id?.let { it to claim } }
            .groupBy({ it.first }, { it.second })
            .forEach { (sourceId, claims) ->
                if (claims.size > 1) {
                    blocks += claimBlock(evidenceBySource[sourceId])
                }
            }
        snapshot.foreignClaims.forEach { foreign ->
            blocks += claimBlock(evidenceBySource[foreign.source_id])
        }

        val provenSourceIds = mutableSetOf<String>()
        snapshot.itemClaims.forEach { claim ->
            val sourceId = claim.item_source_id
            if (claim.intake_disposition != INTAKEN_DISPOSITION) {
                // A rejected/failed row that still names a formally created source disagrees with
                // the source about the same physical row; it cannot authorize a member silently.
                if (sourceId != null && evidenceBySource[sourceId]?.confirmation_id != null) {
                    blocks += claimBlock(evidenceBySource[sourceId])
                }
                return@forEach
            }
            if (sourceId == null || claim.resolved_source_id == null) {
                // The session recorded a committed row but its source cannot be read; the formal
                // member set may be larger than what is enumerable, so the precheck fails closed.
                blocks += ImportSessionUndoBlock(ImportSessionUndoBlockKind.MEMBER_EVIDENCE_UNPROVEN)
                return@forEach
            }
            val identityMatches =
                claim.source_input_ref == inputRef &&
                    claim.source_ordinal == claim.item_ordinal &&
                    claim.source_owner_request_id == claim.item_intake_request_id
            if (!identityMatches) {
                blocks += claimBlock(evidenceBySource[sourceId])
                return@forEach
            }
            provenSourceIds += sourceId
        }

        val memberRows = mutableListOf<EvidenceRow>()
        snapshot.evidenceRows.forEach { row ->
            val provenByReceipt =
                row.receipt_outcome == RECEIPT_ACCEPTED && row.receipt_source_id == row.source_id
            val proven = row.source_id in provenSourceIds || provenByReceipt
            if (row.confirmation_id == null || row.candidate_id == null || row.transaction_id == null) {
                // A confirmed status without a readable creation confirmation is a missing
                // prerequisite: the row may be a formal member that cannot be enumerated, so it
                // blocks instead of disappearing from the member set.
                if (row.confirmation_id != null || row.candidate_status == CANDIDATE_CONFIRMED) {
                    blocks += block(ImportSessionUndoBlockKind.MEMBER_STATE_INCOMPLETE, row)
                }
                return@forEach
            }
            memberRows += row
            if (!proven) {
                blocks += block(ImportSessionUndoBlockKind.MEMBER_EVIDENCE_UNPROVEN, row)
            }
            if (row.initial_version_id == null) {
                blocks += block(ImportSessionUndoBlockKind.MEMBER_NOT_CREATED, row)
            }
            // Undo appends a void; the recycle bin's restore is the only way back. A member whose
            // stored kind can never pass the P7-05 restore gate would therefore be a one-way loss,
            // so the whole batch blocks instead of voiding an unrecoverable member.
            val kind = row.transaction_kind?.let { stored -> TransactionKind.entries.find { it.name == stored } }
            if (kind == null || !isP705RestoreSupportedKind(kind)) {
                blocks += block(ImportSessionUndoBlockKind.MEMBER_KIND_NOT_RESTORABLE, row)
            }
            val isEffective = row.is_effective
            if (row.current_version_id == null || isEffective == null) {
                blocks += block(ImportSessionUndoBlockKind.MEMBER_STATE_INCOMPLETE, row)
            } else {
                if (row.void_sequence != 0L || isEffective == 0L) {
                    blocks += block(ImportSessionUndoBlockKind.ALREADY_VOIDED, row)
                }
                if (row.initial_version_id != null && row.current_version_id != row.initial_version_id) {
                    blocks += block(ImportSessionUndoBlockKind.LATER_VERSION, row)
                }
                if (row.current_route_sequence != row.authorized_route_sequence) {
                    blocks += block(ImportSessionUndoBlockKind.ROUTE_SEQUENCE_CHANGED, row)
                }
            }
            if (row.annotation_count > 0L) {
                blocks += block(ImportSessionUndoBlockKind.ANNOTATION_ADDED, row)
            }
            if (row.active_evidence_link_count > 0L || row.blocking_reconciliation_count > 0L) {
                blocks += block(ImportSessionUndoBlockKind.RECONCILIATION_DEPENDENCY, row)
            }
            if (row.void_sequence == 0L && row.void_request_count > 0L) {
                blocks += block(ImportSessionUndoBlockKind.MEMBER_CLAIM_CONFLICT, row)
            }
        }

        val members = orderedMembers(memberRows.map(::memberOf))
        // Two confirmations may not authorize the same transaction twice: voiding it twice would
        // hit the sequence guard and roll back, so refuse the conflicting claim up front.
        members
            .groupBy { it.transactionId }
            .filterValues { it.size > 1 }
            .forEach { (transactionId, duplicates) ->
                duplicates.forEach { member ->
                    blocks +=
                        ImportSessionUndoBlock(
                            ImportSessionUndoBlockKind.MEMBER_CLAIM_CONFLICT,
                            candidateId = member.candidateId,
                            transactionId = transactionId,
                        )
                }
            }

        blocks += evaluateRefundBlocks(ledgerId, members)
        return Precheck(members = members, blocks = blocks.distinct())
    }

    /**
     * Asks the batch 3 seam once for the whole member set. A map that omits a requested original
     * cannot prove that original's dependency and is treated as unavailable, never as "no refund".
     */
    private fun evaluateRefundBlocks(
        ledgerId: LedgerId,
        members: List<ImportSessionUndoMember>,
    ): List<ImportSessionUndoBlock> {
        if (members.isEmpty()) return emptyList()
        val memberIds = members.map { it.transactionId }.toSet()
        val dependency =
            try {
                refundDependencyReader.effectiveRefundTransactionIds(ledgerId, memberIds)
            } catch (_: Exception) {
                ImportSessionUndoRefundDependency.Unavailable
            }
        return when (dependency) {
            ImportSessionUndoRefundDependency.Unavailable ->
                listOf(ImportSessionUndoBlock(ImportSessionUndoBlockKind.REFUND_DEPENDENCY_UNAVAILABLE))
            is ImportSessionUndoRefundDependency.Known -> {
                val refundsByOriginal = dependency.refundTransactionIdsByOriginal
                if (!refundsByOriginal.keys.containsAll(memberIds)) {
                    listOf(ImportSessionUndoBlock(ImportSessionUndoBlockKind.REFUND_DEPENDENCY_UNAVAILABLE))
                } else {
                    buildList {
                        memberIds.forEach { originalTransactionId ->
                            // A refund that is itself a member is voided with its original and is
                            // not an external dependency; anything else blocks its original.
                            refundsByOriginal
                                .getValue(originalTransactionId)
                                .filter { it !in memberIds }
                                .forEach { _ ->
                                    add(
                                        ImportSessionUndoBlock(
                                            ImportSessionUndoBlockKind.EXTERNAL_REFUND_DEPENDENCY,
                                            transactionId = originalTransactionId,
                                        ),
                                    )
                                }
                        }
                    }
                }
            }
        }
    }

    private fun loadSnapshot(
        ledgerId: String,
        inputRef: String,
    ): SessionSnapshot =
        SessionSnapshot(
            evidenceRows =
                database.importSessionUndoQueries
                    .importSessionUndoEvidenceRows(ledgerId, inputRef)
                    .executeAsList(),
            itemClaims =
                database.importSessionUndoQueries
                    .importSessionUndoItemClaims(ledgerId, inputRef)
                    .executeAsList(),
            foreignClaims =
                database.importSessionUndoQueries
                    .importSessionUndoForeignSourceClaims(ledgerId, inputRef)
                    .executeAsList(),
        )

    private fun sessionExists(
        ledgerId: String,
        inputRef: String,
    ): Boolean =
        database.importSessionUndoQueries
            .importSessionUndoHeader(ledgerId, inputRef)
            .executeAsOneOrNull() != null

    private fun memberOf(row: EvidenceRow): ImportSessionUndoMember =
        ImportSessionUndoMember(
            candidateId = requireNotNull(row.candidate_id),
            transactionId = requireNotNull(row.transaction_id),
            initialVersionId = row.initial_version_id,
            authorizedRouteSequence = row.authorized_route_sequence,
            voidSequence = row.void_sequence,
        )

    private fun orderedMembers(members: List<ImportSessionUndoMember>): List<ImportSessionUndoMember> = members.sortedWith(compareBy({ it.candidateId }, { it.transactionId }))

    private fun block(
        kind: ImportSessionUndoBlockKind,
        row: EvidenceRow,
    ): ImportSessionUndoBlock =
        ImportSessionUndoBlock(
            kind = kind,
            candidateId = row.candidate_id,
            transactionId = row.transaction_id,
        )

    private fun claimBlock(evidence: EvidenceRow?): ImportSessionUndoBlock =
        ImportSessionUndoBlock(
            kind = ImportSessionUndoBlockKind.MEMBER_CLAIM_CONFLICT,
            candidateId = evidence?.candidate_id,
            transactionId = evidence?.transaction_id,
        )

    private fun conflict(request: ImportSessionUndoRequest): ImportSessionUndoResult = ImportSessionUndoResult.RequestIdentityConflict(request.ledgerId, request.requestId)
}

/**
 * Default seam wiring: an unwired refund reader cannot prove the absence of an external effective
 * refund, so the whole batch stays blocked (fail closed) instead of silently assuming none.
 */
val failClosedImportSessionUndoRefundDependency: ImportSessionUndoRefundDependencyReader =
    ImportSessionUndoRefundDependencyReader { _, _ -> ImportSessionUndoRefundDependency.Unavailable }

private typealias EvidenceRow = com.unifiedledger.data.db.ImportSessionUndoEvidenceRows
private typealias ItemClaimRow = com.unifiedledger.data.db.ImportSessionUndoItemClaims
private typealias ForeignClaimRow = com.unifiedledger.data.db.ImportSessionUndoForeignSourceClaims

/** One snapshot of the session evidence, read inside a single SQLDelight transaction. */
private data class SessionSnapshot(
    val evidenceRows: List<EvidenceRow>,
    val itemClaims: List<ItemClaimRow>,
    val foreignClaims: List<ForeignClaimRow>,
)

/** The classified member list plus every reason the whole batch cannot be undone. */
private data class Precheck(
    val members: List<ImportSessionUndoMember>,
    val blocks: List<ImportSessionUndoBlock>,
)

private const val EXPLICIT_MANUAL_SAVE_MARKER = "explicit_manual_save"
private const val INTAKEN_DISPOSITION = "intaken"
private const val RECEIPT_ACCEPTED = "accepted"
private const val CANDIDATE_CONFIRMED = "confirmed"

/** Rolls the whole SQLDelight transaction back while carrying the typed result out. */
private class ImportSessionUndoFailure(
    val result: ImportSessionUndoResult,
) : RuntimeException()
