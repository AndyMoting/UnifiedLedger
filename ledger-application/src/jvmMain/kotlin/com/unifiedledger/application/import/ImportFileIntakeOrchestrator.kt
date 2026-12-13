package com.unifiedledger.application.import

import com.unifiedledger.application.ExecuteImportIntake
import com.unifiedledger.application.IMPORT_INTAKE_MAX_ACCEPTED_RECORDS
import com.unifiedledger.application.IMPORT_SESSION_ITEM_FLUSH_BATCH
import com.unifiedledger.application.IMPORT_SESSION_ITEM_REVIEW_MARKER_PREFIX
import com.unifiedledger.application.ImportBatchParserDiagnostic
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportCompleteness
import com.unifiedledger.application.ImportFileIntakeInput
import com.unifiedledger.application.ImportFileIntakeOutcome
import com.unifiedledger.application.ImportFileIntakePort
import com.unifiedledger.application.ImportFormatAvailability
import com.unifiedledger.application.ImportFormatCapabilities
import com.unifiedledger.application.ImportFormatUnavailableReason
import com.unifiedledger.application.ImportFundingState
import com.unifiedledger.application.ImportIntakeBatchFailure
import com.unifiedledger.application.ImportIntakeRecordDisposition
import com.unifiedledger.application.ImportIntakeRecordSummary
import com.unifiedledger.application.ImportIntakeRequest
import com.unifiedledger.application.ImportIntakeResult
import com.unifiedledger.application.ImportPaymentProfile
import com.unifiedledger.application.ImportReadableFields
import com.unifiedledger.application.ImportRecordKind
import com.unifiedledger.application.ImportRequestIdentity
import com.unifiedledger.application.ImportReturnedIdKind
import com.unifiedledger.application.ImportSessionHeaderConflictException
import com.unifiedledger.application.ImportSessionItemDisposition
import com.unifiedledger.application.ImportSessionItemPort
import com.unifiedledger.application.ImportSessionItemWrite
import com.unifiedledger.application.ImportSourceFacts
import com.unifiedledger.application.SelfEntryPrefill
import com.unifiedledger.application.aggregateImportIntakeRecords
import com.unifiedledger.application.import.alipay.AlipayBatchResult
import com.unifiedledger.application.import.alipay.AlipayCsvParser
import com.unifiedledger.application.import.alipay.AlipayDiagnostic
import com.unifiedledger.application.import.alipay.AlipayRowResult
import com.unifiedledger.application.import.ccb.CcbBatchResult
import com.unifiedledger.application.import.ccb.CcbBillParser
import com.unifiedledger.application.import.ccb.CcbDiagnostic
import com.unifiedledger.application.import.ccb.CcbRowResult
import com.unifiedledger.application.import.cmb.CmbBatchResult
import com.unifiedledger.application.import.cmb.CmbBillParser
import com.unifiedledger.application.import.cmb.CmbDiagnostic
import com.unifiedledger.application.import.cmb.CmbRowResult
import com.unifiedledger.application.import.selfentry.SELF_ENTRY_CANDIDATE_RULE
import com.unifiedledger.application.import.selfentry.SelfEntryBatchResult
import com.unifiedledger.application.import.selfentry.SelfEntryDiagnostic
import com.unifiedledger.application.import.selfentry.SelfEntryMatchInputs
import com.unifiedledger.application.import.selfentry.SelfEntryMatchOutcome
import com.unifiedledger.application.import.selfentry.SelfEntryNameMatcher
import com.unifiedledger.application.import.selfentry.SelfEntryRowResult
import com.unifiedledger.application.import.selfentry.SelfEntryXlsxParser
import com.unifiedledger.application.import.selfentry.toMatchBasis
import com.unifiedledger.application.import.wechat.WechatBatchResult
import com.unifiedledger.application.import.wechat.WechatBillParser
import com.unifiedledger.application.import.wechat.WechatDiagnostic
import com.unifiedledger.application.import.wechat.WechatRowResult
import com.unifiedledger.domain.LedgerId
import java.nio.charset.Charset
import kotlin.coroutines.cancellation.CancellationException

/**
 * P7-04.B jvmMain intake orchestration (D-146, spec section 4.2.3, frozen flow (a)-(g)).
 *
 * (a) matrix gate: a format the matrix does not declare available on the platform is a typed
 * [ImportIntakeBatchFailure.FormatUnavailable] with reason
 * [ImportFormatUnavailableReason.PENDING_DEVICE_VERIFICATION] — zero read, zero parse. After
 * the A-04.2 flip every frozen matrix format is AVAILABLE on both platforms, so this branch
 * is currently unreachable; it is retained as preserved code so a future format entering the
 * matrix in the pending state fails typed instead of silently dispatching. (b) GB18030
 * runtime probe (Alipay CSV only): an unsupported charset is a typed
 * [ImportFormatUnavailableReason.CHARSET_UNSUPPORTED]; the probe lives here in the
 * orchestration, the parser stays unchanged (spec R-11). (c) dispatch to the jvmMain parser
 * of the format. (d) L2 bound: more than [IMPORT_INTAKE_MAX_ACCEPTED_RECORDS] accepted
 * records is a typed [ImportIntakeBatchFailure.BatchExceedsLimit] carrying the actual
 * count — zero intake writes, zero truncation. (e)/(f) per accepted record one
 * [ImportIntakeRequest] with the session's shared opaque handle and the session-stable
 * per-record requestId, dispatched through [ExecuteImportIntake]; a retry within the session
 * reuses the same identities, so it rides the spine's request-level idempotency. A record
 * whose execution raises (DEF-IMPORT-ENOSPC-CRASH-01) stops the dispatch: the remaining
 * records never reach the spine, the call returns the typed
 * [ImportIntakeBatchFailure.StorageUnavailable], and records already committed keep their
 * outcomes. (f2) when a session-item writer is wired, the session header commits after the parse
 * and the accepted-record bound and before the first source dispatch (D-372 batch 5), so an
 * interrupted pick still states how many physical rows it had; each known row disposition then
 * flushes in a bounded batch ([sessionItemFlushBatch]) instead of one row-per-transaction, with
 * the tail flushed after the loop. The header's expected count is the parsed physical-row count,
 * and a NoChange replay recovers the row's spine ids from the original receipt instead of writing
 * a second effect. (g) aggregation per the frozen fold.
 *
 * Per-row parser rejections are carried in the summaries as safe-location digests only
 * (code/severity/scope/ordinal/field role — D-097/D06); raw row content, file names and
 * personal identifiers never reach the outcome.
 *
 * P8-04 i3a (D-18): the SELF_ENTRY arm name-matches every accepted row against the input's
 * catalog snapshot — one matcher per dispatch, indexes assembled once. The match outcome is
 * a prefill-draft and display carrier only (D-017: matching never decides; D-016: the match
 * inputs are session data, never part of the content fingerprint). A [SelfEntryMatchOutcome.Matched]
 * row keeps its parsed completeness and rides the rule override `self_entry_v1`; an
 * [SelfEntryMatchOutcome.Unmatched] row (including every ambiguous face — D-18 counts
 * ambiguity as no match) has its completeness DEMOTED from VALID_COMPLETE to
 * VALID_INCOMPLETE before the request is built — exactly the D-6 failure semantics, so the
 * demoted row lands on the low `confidenceFor` value and never reaches the
 * VALID_COMPLETE+SETTLED duplicate-family gate — and its summary carries the typed
 * [SelfEntryMatchBasis] (D-19 display data, consumed by i3b). An input without a catalog
 * (every construction predating i3a) leaves the rows' completeness untouched and carries no
 * basis — matching is simply absent.
 */
class JvmImportFileIntake(
    private val ledgerId: LedgerId,
    private val executeIntake: ExecuteImportIntake,
    private val candidateGeneratedAt: () -> String,
    private val charsetSupported: (name: String) -> Boolean = Charset::isSupported,
    /**
     * D-372 batch 2b: the optional `import_session_item` writer for this file pick's physical
     * rows. Null (every pre-batch construction) writes no session row at all.
     */
    private val sessionItems: ImportSessionItemPort? = null,
    /**
     * D-372 batch 5: how many known row dispositions one session-item transaction carries
     * ([IMPORT_SESSION_ITEM_FLUSH_BATCH] by default). Bounded so a full-cap pick stays a bounded
     * number of commits; it is a constructor parameter so a test can observe the batching without
     * a 500-row fixture.
     */
    private val sessionItemFlushBatch: Int = IMPORT_SESSION_ITEM_FLUSH_BATCH,
) : ImportFileIntakePort {
    init {
        require(sessionItemFlushBatch >= 1) { "sessionItemFlushBatch must be at least 1" }
    }

    override fun intake(input: ImportFileIntakeInput): ImportFileIntakeOutcome {
        val descriptor = ImportFormatCapabilities.byIdentifier(input.format)
        val session = input.session
        val inputRef = session.inputRef

        // (a) Format capability matrix gate.
        if (descriptor.availabilityOn(input.platform) != ImportFormatAvailability.AVAILABLE) {
            return ImportFileIntakeOutcome.Rejected(
                ImportIntakeBatchFailure.FormatUnavailable(
                    formatId = descriptor.identifier,
                    formatDisplayName = descriptor.displayName,
                    reason = ImportFormatUnavailableReason.PENDING_DEVICE_VERIFICATION,
                ),
            )
        }

        // (b) GB18030 runtime probe: the Alipay parser falls back to GB18030 and eagerly
        // resolves the charset on first use, so the probe must run before the dispatch.
        if (descriptor.identifier == ImportFormatCapabilities.ALIPAY_CSV.identifier &&
            !charsetSupported(ALIPAY_FALLBACK_CHARSET)
        ) {
            return ImportFileIntakeOutcome.Rejected(
                ImportIntakeBatchFailure.FormatUnavailable(
                    formatId = descriptor.identifier,
                    formatDisplayName = descriptor.displayName,
                    reason = ImportFormatUnavailableReason.CHARSET_UNSUPPORTED,
                ),
            )
        }

        // (c) Parser dispatch; a whole-batch typed rejection stays typed here (zero intake).
        val parsed =
            when (descriptor.identifier) {
                ImportFormatCapabilities.WECHAT_XLSX.identifier -> parseWechat(inputRef, input.bytes)
                ImportFormatCapabilities.ALIPAY_CSV.identifier -> parseAlipay(inputRef, input.bytes)
                ImportFormatCapabilities.CMB_CSV.identifier -> parseCmb(inputRef, input.bytes)
                ImportFormatCapabilities.CCB_XLS.identifier -> parseCcb(inputRef, input.bytes)
                ImportFormatCapabilities.SELF_ENTRY_XLSX.identifier -> parseSelfEntry(inputRef, input.bytes)
                else -> throw IllegalArgumentException("no parser for format ${descriptor.identifier.value}")
            }
        if (parsed is ParsedBatch.WholeBatchRejection) {
            return ImportFileIntakeOutcome.Rejected(ImportIntakeBatchFailure.ParserRejected(parsed.diagnostic))
        }
        val records = (parsed as ParsedBatch.Records).records

        // (d) L2 accepted-record bound: accepted records only (parser-rejected rows do not
        // count); over the bound = typed batch failure with the actual count, zero intake
        // writes, zero truncation.
        val acceptedCount = records.count { it is ParsedRecord.Accepted }
        if (acceptedCount > IMPORT_INTAKE_MAX_ACCEPTED_RECORDS) {
            return ImportFileIntakeOutcome.Rejected(
                ImportIntakeBatchFailure.BatchExceedsLimit(actualAcceptedRecords = acceptedCount),
            )
        }

        // (e) Audit-time source for this dispatch; identities come from the session (one
        // shared handle, per-record memoized requestIds).
        val generatedAt = candidateGeneratedAt()

        // P8-04 i3a (D-18): one matcher per dispatch over the input's catalog snapshot; the
        // name indexes are assembled once here and reused for every row. A null catalog
        // (every pre-i3a construction) disables the SELF_ENTRY arm's matching entirely.
        val selfEntryMatcher = input.catalog?.let { SelfEntryNameMatcher(it) }

        // (f) Per-record dispatch through the spine use case.
        val summaries = mutableListOf<ImportIntakeRecordSummary>()
        val newCandidateIds = mutableListOf<ImportCandidateId>()
        // D-372 batch 2b/5: one session record per physical row, flushed in bounded batches to
        // the optional session-item writer below. The header's expected count and these rows must
        // agree. A construction without the writer stays byte-identical to the pre-batch
        // behaviour: no row is collected, no header is written and no source-id gate fires.
        val sessionWriter = sessionItems
        val sessionItemWrites = mutableListOf<ImportSessionItemWrite>()

        // D-372 batch 5: the session header commits here — after the parse and the accepted-record
        // bound, before the first source dispatch — so a crash from this point on leaves a session
        // that states its physical-row count. From here the pick is replayable: re-dispatching the
        // same session reuses the same handle and request ids, and recovery can tell a lost row
        // from a row that never existed. A raised write means no header landed: the call stops
        // with the typed storage failure before any source dispatch, so a session it cannot
        // describe is never started. Coroutine cancellation is rethrown and a fatal `Error` is
        // never caught (same boundary as the per-record dispatch below). A header that disagrees
        // with the stored one is an identity conflict, not a storage verdict: it lands as its own
        // pre-dispatch rejection ([ImportIntakeBatchFailure.SessionIdentityConflict]) instead of a
        // retryable storage failure.
        if (sessionWriter != null) {
            try {
                sessionWriter.recordSessionHeader(
                    ledgerId = ledgerId,
                    inputRef = inputRef,
                    formatId = descriptor.identifier.value,
                    expectedRecordCount = records.size,
                    createdAt = generatedAt,
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: ImportSessionHeaderConflictException) {
                // D-372 batch 5: the handle already names a different session. Decided
                // before the first dispatch and mapped to its own pre-dispatch member, so the
                // caller sees a normal landing (zero intake writes, no partial batch) and the
                // copy can send the user back to a fresh pick instead of a retry of this handle.
                return ImportFileIntakeOutcome.Rejected(ImportIntakeBatchFailure.SessionIdentityConflict)
            } catch (_: Exception) {
                return ImportFileIntakeOutcome.Rejected(ImportIntakeBatchFailure.StorageUnavailable)
            }
        }

        for (record in records) {
            when (record) {
                is ParsedRecord.Rejected -> {
                    summaries +=
                        ImportIntakeRecordSummary(
                            recordOrdinal = record.ordinal,
                            disposition = ImportIntakeRecordDisposition.PARSER_REJECTED,
                            diagnosticCode = record.diagnostic.code,
                            diagnosticSeverity = record.diagnostic.severity,
                            diagnosticScope = record.diagnostic.scope,
                            diagnosticFieldRole = record.diagnostic.fieldRole,
                        )
                    if (sessionWriter != null) {
                        sessionItemWrites +=
                            ImportSessionItemWrite(
                                recordOrdinal = record.ordinal,
                                disposition = ImportSessionItemDisposition.PARSER_REJECTED,
                                selected = false,
                                diagnosticCode = record.diagnostic.code,
                                diagnosticSeverity = record.diagnostic.severity,
                                diagnosticScope = record.diagnostic.scope,
                                diagnosticFieldRole = record.diagnostic.fieldRole,
                            )
                    }
                }
                is ParsedRecord.Accepted -> {
                    // P8-04 i3a (D-18): the self-entry arm matches against the catalog
                    // snapshot first; the outcome shapes the request (completeness demotion)
                    // and the summary (the D-19 basis). The rule override rides the ARM
                    // itself (every self-entry candidate is `self_entry_v1`, with or without
                    // a catalog); matching, the basis and the demotion need the catalog. All
                    // other formats keep the exact pre-i3a shape.
                    val matchInputs = record.matchInputs
                    val matchOutcome = matchInputs?.let { inputs -> selfEntryMatcher?.match(inputs, record.recordKind, record.facts.directionToken) }
                    // Hoisted once per record: the basis exists exactly when both the verbatim
                    // inputs and the matched outcome exist (null matchInputs => null basis).
                    val matchBasis = matchInputs?.let { inputs -> matchOutcome?.toMatchBasis(inputs) }
                    // P8-04 i3b (D-18/D-017): the prefill exists exactly when the match fully
                    // resolved — the matched ids seed the session decision drafts as INITIAL
                    // VALUES only (blank slots stay null; a Unmatched row carries no prefill,
                    // its basis reason tokens carry the display instead).
                    val selfEntryPrefill =
                        (matchOutcome as? SelfEntryMatchOutcome.Matched)?.let { matched ->
                            SelfEntryPrefill(
                                categoryId = matched.categoryId,
                                fundingAccountId = matched.fundingAccountId,
                                fromAccountId = matched.fromAccountId,
                                toAccountId = matched.toAccountId,
                            )
                        }
                    val completeness =
                        if (matchOutcome is SelfEntryMatchOutcome.Unmatched && record.completeness == ImportCompleteness.VALID_COMPLETE) {
                            ImportCompleteness.VALID_INCOMPLETE
                        } else {
                            record.completeness
                        }
                    val request =
                        ImportIntakeRequest(
                            identity = ImportRequestIdentity(ledgerId, session.requestIdFor(record.ordinal)),
                            inputRef = inputRef,
                            recordOrdinal = record.ordinal,
                            recordKind = record.recordKind,
                            facts = record.facts,
                            completeness = completeness,
                            candidateGeneratedAt = generatedAt,
                            paymentProfile = record.paymentProfile,
                            candidateRuleOverride = if (matchInputs != null) SELF_ENTRY_CANDIDATE_RULE else null,
                            // D-376 batch 1: the parser's display-only readable texts ride beside
                            // the facts; they never enter the fingerprint or dedup.
                            readableFields = record.readableFields,
                        )
                    // DEF-IMPORT-ENOSPC-CRASH-01 (D-276 item 2): the catch wraps this dispatch
                    // call only — never the parser above, never the aggregation below. An
                    // exception raised while executing one record means the attempt produced no
                    // verdict, so the dispatch stops here (the remaining records never reach the
                    // spine) and the whole call returns the typed batch failure. The failure is
                    // deliberately NOT classified against the underlying exception — no message,
                    // cause, or class is carried (D06) — and records committed before it keep
                    // their outcomes, so the outcome never claims a zero-write batch.
                    // Two things are NOT storage verdicts and stay untouched: a fatal `Error`
                    // (never caught — `Exception` only) and coroutine cancellation (rethrown
                    // immediately, so a cancelled dispatch can never surface as a retryable
                    // "import aborted").
                    val result =
                        try {
                            executeIntake.execute(request)
                        } catch (cancellation: CancellationException) {
                            throw cancellation
                        } catch (_: Exception) {
                            return ImportFileIntakeOutcome.Rejected(ImportIntakeBatchFailure.StorageUnavailable)
                        }
                    when (result) {
                        is ImportIntakeResult.Accepted -> {
                            summaries +=
                                ImportIntakeRecordSummary(
                                    recordOrdinal = record.ordinal,
                                    disposition = ImportIntakeRecordDisposition.INTAKE_ACCEPTED,
                                    matchBasis = matchBasis,
                                    // P8-04 i3b: the candidate id rides ONLY the accepted branch
                                    // (shared by every format, so the UI can key the D-19/D-7/D-017
                                    // session display data to its candidate rows uniformly); the
                                    // self-entry arm additionally carries its note and prefill.
                                    candidateId = result.receipt.candidateId,
                                    noteText = record.noteText,
                                    selfEntryPrefill = selfEntryPrefill,
                                )
                            newCandidateIds += result.receipt.candidateId
                            // The row's review marker rides its own session item, never the
                            // diagnostics (a diagnostic would demote the row's completeness).
                            if (sessionWriter != null) {
                                sessionItemWrites +=
                                    sessionItemFor(
                                        record = record,
                                        completeness = completeness,
                                        intakeRequestId = result.receipt.requestId.value,
                                        sourceId = result.receipt.sourceId?.value,
                                    ) ?: return ImportFileIntakeOutcome.Rejected(ImportIntakeBatchFailure.StorageUnavailable)
                            }
                        }
                        is ImportIntakeResult.NoChange -> {
                            summaries +=
                                ImportIntakeRecordSummary(
                                    recordOrdinal = record.ordinal,
                                    disposition = ImportIntakeRecordDisposition.INTAKE_NO_CHANGE,
                                    matchBasis = matchBasis,
                                )
                            // Equivalent replay (D-372 batch 2b): the original receipt carries
                            // the row's spine facts, and its request id is the identity the first
                            // dispatch used. The raw-identity branch has no receipt, so its
                            // request id is read back from the source row's own claim below;
                            // either way the single spine effect is reused, never rewritten.
                            val sourceId =
                                result.receipt?.sourceId?.value
                                    ?: result.returnedIds.firstOrNull { it.kind == ImportReturnedIdKind.SOURCE }?.id
                            if (sessionWriter != null) {
                                val requestId =
                                    result.receipt?.requestId?.value
                                        ?: ownerRequestIdFor(sessionWriter, sourceId)
                                        ?: return ImportFileIntakeOutcome.Rejected(ImportIntakeBatchFailure.StorageUnavailable)
                                sessionItemWrites +=
                                    sessionItemFor(
                                        record = record,
                                        completeness = completeness,
                                        intakeRequestId = requestId,
                                        sourceId = sourceId,
                                    ) ?: return ImportFileIntakeOutcome.Rejected(ImportIntakeBatchFailure.StorageUnavailable)
                            }
                        }
                        is ImportIntakeResult.Rejected -> {
                            summaries +=
                                ImportIntakeRecordSummary(
                                    recordOrdinal = record.ordinal,
                                    disposition = ImportIntakeRecordDisposition.INTAKE_REJECTED,
                                    diagnosticCode = result.diagnostic.code,
                                    diagnosticSeverity = result.diagnostic.severity,
                                    diagnosticScope = result.diagnostic.scope,
                                    matchBasis = matchBasis,
                                )
                            if (sessionWriter != null) {
                                sessionItemWrites +=
                                    ImportSessionItemWrite(
                                        recordOrdinal = record.ordinal,
                                        disposition = ImportSessionItemDisposition.INTAKE_FAILED,
                                        selected = false,
                                        diagnosticCode = result.diagnostic.code,
                                        diagnosticSeverity = result.diagnostic.severity,
                                        diagnosticScope = result.diagnostic.scope,
                                    )
                            }
                        }
                    }
                }
            }
            // D-372 batch 5: a bounded batch of known dispositions leaves for storage as soon as
            // it is full, so the session keeps pace with the dispatch instead of holding 10,000
            // rows in memory. One transaction per batch bounds the IO; a crash loses at most the
            // rows after the last flush, which recovery then explains by receipt or counts as
            // unlocated. A raised write is the typed storage failure, never swallowed.
            if (sessionWriter != null && sessionItemWrites.size >= sessionItemFlushBatch) {
                val failure = flushSessionItems(sessionWriter, inputRef, sessionItemWrites)
                if (failure != null) return ImportFileIntakeOutcome.Rejected(failure)
            }
        }

        // (f2) D-372 batch 5: the tail of the session rows, including an empty session whose
        // header already carries expected_record_count 0. A failure here is surfaced as the same
        // typed storage failure the per-record dispatch uses, never swallowed: a lost row would
        // make the session disagree with the spine while the import reports success. Coroutine
        // cancellation is not a storage verdict and is rethrown (a fatal `Error` is never
        // caught); records committed before the failure keep their outcomes, and every write is
        // keyed on (ledger, input_ref, ordinal), so no row — and no stored selection — is
        // rewritten by a retry.
        if (sessionWriter != null && sessionItemWrites.isNotEmpty()) {
            val failure = flushSessionItems(sessionWriter, inputRef, sessionItemWrites)
            if (failure != null) return ImportFileIntakeOutcome.Rejected(failure)
        }

        // (g) Frozen aggregation fold.
        return aggregateImportIntakeRecords(summaries, newCandidateIds)
    }

    // D-372 batch 5: one bounded batch of known dispositions, in one storage transaction. The
    // batch is written from a snapshot so a writer that keeps the list cannot observe later
    // appends, and it is cleared only after the write returned, so a failure leaves the batch
    // pending rather than pretending it was stored.
    private fun flushSessionItems(
        writer: ImportSessionItemPort,
        inputRef: String,
        pending: MutableList<ImportSessionItemWrite>,
    ): ImportIntakeBatchFailure? =
        try {
            writer.recordSessionItemProgress(ledgerId, inputRef, pending.toList())
            pending.clear()
            null
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            ImportIntakeBatchFailure.StorageUnavailable
        }

    // D-372 batch 2b: one session record per physical row. A NO_FUNDS source is still committed
    // by the spine (source, evidence, candidate, the closed/failed duplicate group, status and
    // receipt) but it forms no formal posting, so the session records `skipped_no_funds` and does
    // not select it by default — no new routing semantics are added here. An `intaken` row needs
    // both spine ids (the table's CHECK); losing one is a fail-closed storage failure, never a
    // silently dropped row. Selection uses the spine's own confirmability predicate (complete
    // and settled) and defaults to selected only then; the later UI still overrides it against
    // the authoritative duplicate state.
    private fun sessionItemFor(
        record: ParsedRecord.Accepted,
        completeness: ImportCompleteness,
        intakeRequestId: String?,
        sourceId: String?,
    ): ImportSessionItemWrite? {
        val disposition =
            if (record.facts.fundingState == ImportFundingState.NO_FUNDS) {
                ImportSessionItemDisposition.SKIPPED_NO_FUNDS
            } else {
                ImportSessionItemDisposition.INTAKEN
            }
        if (disposition == ImportSessionItemDisposition.INTAKEN &&
            (intakeRequestId == null || sourceId == null)
        ) {
            return null
        }
        return ImportSessionItemWrite(
            recordOrdinal = record.ordinal,
            disposition = disposition,
            selected = sessionItemSelectedByDefault(disposition, completeness, record.facts.fundingState),
            intakeRequestId = intakeRequestId,
            sourceId = sourceId,
            reviewMarker = record.reviewFlags?.let { IMPORT_SESSION_ITEM_REVIEW_MARKER_PREFIX + it },
        )
    }

    // D-372 batch 2b closure: the raw-identity NoChange result carries no receipt, so its owner
    // request is read back from the already-written source row. A missing row or read failure is
    // fail-closed here — never a foreign-key failure at insert time.
    private fun ownerRequestIdFor(
        writer: ImportSessionItemPort,
        sourceId: String?,
    ): String? {
        if (sourceId == null) return null
        return try {
            writer.ownerRequestId(ledgerId, sourceId)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            null
        }
    }

    // ------------------------------------------------------------------ parser adapters

    private sealed interface ParsedBatch {
        class WholeBatchRejection(
            val diagnostic: ImportBatchParserDiagnostic,
        ) : ParsedBatch

        class Records(
            val records: List<ParsedRecord>,
        ) : ParsedBatch
    }

    private sealed interface ParsedRecord {
        val ordinal: Int

        class Accepted(
            override val ordinal: Int,
            val recordKind: ImportRecordKind,
            val facts: ImportSourceFacts,
            val completeness: ImportCompleteness,
            val paymentProfile: ImportPaymentProfile?,
            /**
             * P8-04 i3a (D-18): the self-entry row's verbatim name inputs, folded into the
             * dispatch arm (not dropped at the boundary anymore); null on every other arm
             * keeps the four frozen arms byte-identical.
             */
            val matchInputs: SelfEntryMatchInputs? = null,
            /**
             * P8-04 i3b (D-7): the self-entry row's 备注 cell text, display-only (carried to
             * the summary's [ImportIntakeRecordSummary.noteText]; import_source_record has no
             * note column — D-016, zero persistence); null on every other arm.
             */
            val noteText: String? = null,
            /**
             * D-372 batch 2b: the parser's review markers for this row (WeChat
             * `refund-marker` for an original expense whose row carries a refund marker).
             * Never a diagnostic — the row keeps its parsed completeness; null on every arm
             * whose parser sets none, which keeps those arms byte-identical.
             */
            val reviewFlags: String? = null,
            /**
             * D-376 batch 1: the parser's display-only readable texts, relayed verbatim into the
             * request. Null on every arm whose parser sets none.
             */
            val readableFields: ImportReadableFields? = null,
        ) : ParsedRecord

        class Rejected(
            override val ordinal: Int,
            val diagnostic: ImportBatchParserDiagnostic,
        ) : ParsedRecord
    }

    private fun parseWechat(
        inputRef: String,
        bytes: ByteArray,
    ): ParsedBatch =
        toParsedBatch(WechatBillParser.parse(inputRef, bytes)) { row ->
            when (row) {
                is WechatRowResult.Accepted ->
                    ParsedRecord.Accepted(
                        row.recordOrdinal,
                        row.recordKind,
                        row.facts,
                        row.completeness,
                        null,
                        reviewFlags = row.reviewFlags,
                        readableFields = row.readableFields,
                    )
                is WechatRowResult.Rejected -> ParsedRecord.Rejected(row.recordOrdinal, row.diagnostics.first().toDigest())
            }
        }

    private fun parseAlipay(
        inputRef: String,
        bytes: ByteArray,
    ): ParsedBatch =
        toParsedBatch(AlipayCsvParser.parse(inputRef, bytes)) { row ->
            when (row) {
                is AlipayRowResult.Accepted ->
                    ParsedRecord.Accepted(
                        row.recordOrdinal,
                        row.recordKind,
                        row.facts,
                        row.completeness,
                        row.paymentProfile,
                        reviewFlags = row.reviewFlags,
                        readableFields = row.readableFields,
                    )
                is AlipayRowResult.Rejected -> ParsedRecord.Rejected(row.recordOrdinal, row.diagnostics.first().toDigest())
            }
        }

    private fun parseCmb(
        inputRef: String,
        bytes: ByteArray,
    ): ParsedBatch =
        toParsedBatch(CmbBillParser.parse(inputRef, bytes)) { row ->
            when (row) {
                is CmbRowResult.Accepted ->
                    ParsedRecord.Accepted(
                        row.recordOrdinal,
                        row.recordKind,
                        row.facts,
                        row.completeness,
                        null,
                        reviewFlags = row.reviewFlags,
                        readableFields = row.readableFields,
                    )
                is CmbRowResult.Rejected -> ParsedRecord.Rejected(row.recordOrdinal, row.diagnostics.first().toDigest())
            }
        }

    private fun parseCcb(
        inputRef: String,
        bytes: ByteArray,
    ): ParsedBatch =
        toParsedBatch(CcbBillParser.parse(inputRef, bytes)) { row ->
            when (row) {
                is CcbRowResult.Accepted ->
                    ParsedRecord.Accepted(
                        row.recordOrdinal,
                        row.recordKind,
                        row.facts,
                        row.completeness,
                        null,
                        reviewFlags = row.reviewFlags,
                        readableFields = row.readableFields,
                    )
                is CcbRowResult.Rejected -> ParsedRecord.Rejected(row.recordOrdinal, row.diagnostics.first().toDigest())
            }
        }

    // P8-04 i2 arm (D-13): the same dispatch/error-mapping shape as the four frozen arms —
    // the parser's row results carry no payment profile (v1/v2 kinds only), so the profile
    // slot stays null exactly like the WeChat/CMB/CCB arms. P8-04 i3a (D-18) folds the
    // verbatim name inputs into the arm (the i2 boundary dropped them), so the loop's
    // matcher can consume them. P8-04 i3b (D-7) folds the display-only note text through
    // the same way.
    private fun parseSelfEntry(
        inputRef: String,
        bytes: ByteArray,
    ): ParsedBatch =
        toParsedBatch(SelfEntryXlsxParser.parse(inputRef, bytes)) { row ->
            when (row) {
                is SelfEntryRowResult.Accepted ->
                    ParsedRecord.Accepted(
                        row.recordOrdinal,
                        row.recordKind,
                        row.facts,
                        row.completeness,
                        null,
                        row.matchInputs,
                        row.noteText,
                        readableFields = row.readableFields,
                    )
                is SelfEntryRowResult.Rejected -> ParsedRecord.Rejected(row.recordOrdinal, row.diagnostics.first().toDigest())
            }
        }

    private companion object {
        const val ALIPAY_FALLBACK_CHARSET = "GB18030"

        fun toParsedBatch(
            batch: WechatBatchResult,
            row: (WechatRowResult) -> ParsedRecord,
        ): ParsedBatch = batch.diagnostic?.toDigest()?.let { ParsedBatch.WholeBatchRejection(it) } ?: ParsedBatch.Records(batch.rows.map(row))

        fun toParsedBatch(
            batch: AlipayBatchResult,
            row: (AlipayRowResult) -> ParsedRecord,
        ): ParsedBatch = batch.diagnostic?.toDigest()?.let { ParsedBatch.WholeBatchRejection(it) } ?: ParsedBatch.Records(batch.rows.map(row))

        fun toParsedBatch(
            batch: CmbBatchResult,
            row: (CmbRowResult) -> ParsedRecord,
        ): ParsedBatch = batch.diagnostic?.toDigest()?.let { ParsedBatch.WholeBatchRejection(it) } ?: ParsedBatch.Records(batch.rows.map(row))

        fun toParsedBatch(
            batch: CcbBatchResult,
            row: (CcbRowResult) -> ParsedRecord,
        ): ParsedBatch = batch.diagnostic?.toDigest()?.let { ParsedBatch.WholeBatchRejection(it) } ?: ParsedBatch.Records(batch.rows.map(row))

        fun toParsedBatch(
            batch: SelfEntryBatchResult,
            row: (SelfEntryRowResult) -> ParsedRecord,
        ): ParsedBatch = batch.diagnostic?.toDigest()?.let { ParsedBatch.WholeBatchRejection(it) } ?: ParsedBatch.Records(batch.rows.map(row))
    }
}

/**
 * D-372 batch 2b: the row's initial session selection mirrors the spine's own confirmability
 * predicate. Only an intaken row that is both VALID_COMPLETE and SETTLED starts selected; a
 * complete row whose funding state is UNRESOLVED (a future provider path) stays unselected
 * until the user or the authoritative duplicate state decides.
 */
internal fun sessionItemSelectedByDefault(
    disposition: ImportSessionItemDisposition,
    completeness: ImportCompleteness,
    fundingState: ImportFundingState,
): Boolean =
    disposition == ImportSessionItemDisposition.INTAKEN &&
        completeness == ImportCompleteness.VALID_COMPLETE &&
        fundingState == ImportFundingState.SETTLED

/** Parser diagnostics project onto the D-097 safe-location digest (D06: no raw content). */
internal fun WechatDiagnostic.toDigest(): ImportBatchParserDiagnostic = ImportBatchParserDiagnostic(code, severity, scope, inputRef, recordOrdinal, fieldRole)

internal fun AlipayDiagnostic.toDigest(): ImportBatchParserDiagnostic = ImportBatchParserDiagnostic(code, severity, scope, inputRef, recordOrdinal, fieldRole)

internal fun CmbDiagnostic.toDigest(): ImportBatchParserDiagnostic = ImportBatchParserDiagnostic(code, severity, scope, inputRef, recordOrdinal, fieldRole)

internal fun CcbDiagnostic.toDigest(): ImportBatchParserDiagnostic = ImportBatchParserDiagnostic(code, severity, scope, inputRef, recordOrdinal, fieldRole)

internal fun SelfEntryDiagnostic.toDigest(): ImportBatchParserDiagnostic = ImportBatchParserDiagnostic(code, severity, scope, inputRef, recordOrdinal, fieldRole)
