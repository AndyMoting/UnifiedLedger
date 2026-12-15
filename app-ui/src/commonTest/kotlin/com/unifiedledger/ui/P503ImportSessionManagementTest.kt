package com.unifiedledger.ui

import com.unifiedledger.application.ExplicitManualSave
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportCompleteness
import com.unifiedledger.application.ImportDuplicateCandidateId
import com.unifiedledger.application.ImportDuplicateStatus
import com.unifiedledger.application.ImportFundingState
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.ImportReviewRowsResult
import com.unifiedledger.application.ImportSessionDetail
import com.unifiedledger.application.ImportSessionItemDisposition
import com.unifiedledger.application.ImportSessionItemProvenance
import com.unifiedledger.application.ImportSessionItemRecord
import com.unifiedledger.application.ImportSessionListItem
import com.unifiedledger.application.ImportSessionListPage
import com.unifiedledger.application.ImportSessionRecovery
import com.unifiedledger.application.ImportSessionSelectionPort
import com.unifiedledger.application.ImportSessionSelectionRecord
import com.unifiedledger.application.ImportSessionSelectionWriteResult
import com.unifiedledger.application.ImportSessionUndoBlock
import com.unifiedledger.application.ImportSessionUndoBlockKind
import com.unifiedledger.application.ImportSessionUndoMember
import com.unifiedledger.application.ImportSessionUndoPreviewResult
import com.unifiedledger.application.ImportSessionUndoReceipt
import com.unifiedledger.application.ImportSessionUndoRequest
import com.unifiedledger.application.ImportSessionUndoResult
import com.unifiedledger.application.ImportSessionUnprovenRow
import com.unifiedledger.application.LedgerCurrentState
import com.unifiedledger.application.ParseManualExpenseAmount
import com.unifiedledger.application.RequestId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * D-372 batch 5: the import-session management entry and the session-scoped
 * review list.
 *
 * What these tests pin, and nothing else:
 *
 * - opening one explicit handle filters the list, and a page read under another scope (another
 *   session, or the whole ledger) is ABSORBED — the late-page/refresh guard;
 * - two sessions never mix rows, and switching between them drops the previous scope's rows,
 *   cursor and selection;
 * - the filter is only ever left by the explicit 切回全部;
 * - a reopened session reports what the ledger authoritatively holds (creation confirmations) and
 *   what still needs the user's explicit grant, and it pre-checks nothing;
 * - a header-less pick shows only known facts and never claims completeness;
 * - management paging is round-tokened (a late page cannot land in a later round), appends dedupe
 *   by handle, and a failed read keeps the rows with a visible retry;
 * - the whole-group keep-importing landing persists exactly the retained members' explicit
 *   selection (D-372 batch 5), and a reopened member is still ticked from that persisted override;
 * - the whole family is absorbed on every other surface instead of throwing (no new ISE path).
 */
class P503ImportSessionManagementTest {
    private val ledgerId = LedgerId("ledger-local-test")
    private val cny = CurrencyUnit("CNY", 2)
    private val reducer: P503Reducer = P503ReducerImpl(ParseManualExpenseAmount(), cny)
    private val emptyState = LedgerCurrentState(ledgerId, transactions = emptyList(), balances = emptyList())

    // ---------------------------------------------------------------- fixtures

    private fun row(
        candidateId: String,
        sourceInputRef: String,
    ): ImportReviewRow =
        ImportReviewRow(
            candidateId = ImportCandidateId(candidateId),
            candidateKind = "ordinary_flow",
            sourceInputRef = sourceInputRef,
            amountMinor = 3_580L,
            currencyCode = "CNY",
            currencyPrecision = 2,
            occurredAt = "2026-03-15T02:00:00Z",
            directionToken = "expense",
            statusToken = "trade_success",
            fundingState = ImportFundingState.SETTLED,
            completeness = ImportCompleteness.VALID_COMPLETE,
            contentHash = "sha256:fixed-$candidateId",
            candidateStatus = "pending_confirmation",
            requiresConfirmation = true,
            confidence = "high",
            duplicateStatus = ImportDuplicateStatus.CONFIRMED_DISTINCT,
            paymentProfileVariant = null,
            paymentProfileAssetLegKindToken = null,
            paymentProfileCreditLegKindToken = null,
        )

    private fun overview(view: ImportReviewView): P503AppState.OverviewEmpty =
        P503AppState.OverviewEmpty(
            state = emptyState,
            selectedTab = P503Tab.HOME,
            importSurface = true,
            importReview = view,
        )

    private fun view(
        rows: List<ImportReviewRow> = emptyList(),
        management: ImportSessionManagementView? = null,
    ): ImportReviewView =
        ImportReviewView(
            rows = rows,
            sessionManagement = management,
        )

    private fun listItem(
        handle: String,
        headerBacked: Boolean = true,
    ): ImportSessionListItem =
        ImportSessionListItem(
            inputRef = handle,
            formatId = if (headerBacked) "cmb-csv" else null,
            expectedRecordCount = if (headerBacked) 2L else null,
            createdAt = if (headerBacked) "2026-09-01T00:00:00Z" else null,
            recordedItemCount = if (headerBacked) 2 else 0,
            sourceRecordCount = 2,
            headerBacked = headerBacked,
        )

    private fun pageLoad(
        vararg handles: String,
        next: String? = null,
    ): ImportSessionPageLoad =
        ImportSessionPageLoad.Page(
            ImportSessionListPage(
                sessions = handles.map { listItem(it) },
                nextAfterInputRef = next,
            ),
        )

    private fun item(
        ordinal: Int,
        disposition: ImportSessionItemDisposition = ImportSessionItemDisposition.INTAKEN,
        selected: Boolean = true,
        confirmedTransactionId: String? = null,
        confirmedEffective: Boolean? = null,
        reviewMarker: String? = null,
    ): ImportSessionItemRecord =
        ImportSessionItemRecord(
            recordOrdinal = ordinal,
            disposition = disposition,
            selected = selected,
            intakeRequestId = "request-$ordinal",
            sourceId = "source-$ordinal",
            reviewMarker = reviewMarker,
            provenance = ImportSessionItemProvenance.PERSISTED,
            confirmedTransactionId = confirmedTransactionId,
            confirmedAt = confirmedTransactionId?.let { "2026-09-02T00:00:00Z" },
            confirmedEffective = confirmedEffective,
        )

    private fun recovery(
        inputRef: String = "session-a",
        items: List<ImportSessionItemRecord>,
        expectedRecordCount: Long? = items.size.toLong(),
        unprovenRows: List<ImportSessionUnprovenRow> = emptyList(),
        unlocatedRecordCount: Long = 0L,
    ): ImportSessionRecovery =
        ImportSessionRecovery(
            inputRef = inputRef,
            formatId = "cmb-csv",
            expectedRecordCount = expectedRecordCount,
            createdAt = "2026-09-01T00:00:00Z",
            items = items,
            unprovenRows = unprovenRows,
            unlocatedRecordCount = unlocatedRecordCount,
        )

    private fun filteredTo(
        handle: String,
        rows: List<ImportReviewRow>,
    ): P503AppState.OverviewEmpty = overview(view(rows = rows).copy(openSessionInputRef = handle))

    // ------------------------------------------------- 整组仍然导入 (D-372 batch 5)

    private fun groupMember(
        duplicateId: String,
        candidateId: String,
    ): ImportDuplicateGroupDispositionItem =
        ImportDuplicateGroupDispositionItem(
            candidateId = ImportCandidateId(candidateId),
            duplicateCandidateId = ImportDuplicateCandidateId(duplicateId),
            comparisonSnapshot = "{\"amount_minor\":3580}",
            expectedComparisonFingerprint = "sha256:fixed-$duplicateId",
        )

    private fun itemState(
        duplicateId: String,
        candidateId: String,
        outcome: ImportDuplicateGroupItemResult? = null,
        ordinal: Int = 1,
    ): ImportDuplicateGroupItemState =
        ImportDuplicateGroupItemState(
            item = groupMember(duplicateId, candidateId),
            outcome = outcome,
            ordinal = ordinal,
        )

    private fun groupCardState(
        items: List<ImportDuplicateGroupItemState>,
        totalCount: Int = items.size,
        inputRef: String = "session-a",
        scopeEpoch: Long = 0L,
        keepImportRequested: Boolean = false,
        keepImportRun: ImportGroupKeepImportRun? = null,
    ): P503AppState.OverviewEmpty =
        overview(
            view(
                rows =
                    items.map { item -> row(item.item.candidateId.value, inputRef) },
            ).copy(
                // The session is the EXPLICITLY opened handle: `lastIntakeSession` stays null, the
                // restored-session shape this batch has to make actionable.
                openSessionInputRef = inputRef,
                sessionScopeEpoch = scopeEpoch,
                groupDisposition =
                    ImportDuplicateGroupDispositionPage(
                        inputRef = inputRef,
                        items = items,
                        totalCount = totalCount,
                        keepImportRequested = keepImportRequested,
                        keepImportRun = keepImportRun,
                    ),
            ),
        )

    // ------------------------------------------------- whole-session undo fixtures (D-372 batch 5)

    private fun undoMember(
        candidateId: String,
        transactionId: String = "tx-$candidateId",
    ): ImportSessionUndoMember =
        ImportSessionUndoMember(
            candidateId = candidateId,
            transactionId = transactionId,
            initialVersionId = "version-1-$candidateId",
            authorizedRouteSequence = 0L,
            voidSequence = 0L,
        )

    private fun undoRequest(
        requestId: String = "undo-request-1",
        inputRef: String = "session-a",
        members: List<ImportSessionUndoMember> = listOf(undoMember("candidate-a")),
    ): ImportSessionUndoRequest =
        ImportSessionUndoRequest(
            ledgerId = ledgerId,
            requestId = RequestId(requestId),
            inputRef = inputRef,
            members = members,
            confirmation = ExplicitManualSave,
        )

    private fun availablePreview(
        scopeId: String = "session-a",
        members: List<ImportSessionUndoMember> = listOf(undoMember("candidate-a")),
        blocks: List<ImportSessionUndoBlock> = emptyList(),
    ): ImportSessionUndoPreviewResult.Available =
        ImportSessionUndoPreviewResult.Available(
            scopeId = scopeId,
            fingerprint = "sha256:test",
            members = members,
            blocks = blocks,
        )

    private fun undoView(
        requestId: Long = 1L,
        inputRef: String = "session-a",
        scopeEpoch: Long = 3L,
        phase: ImportSessionUndoPhase = ImportSessionUndoPhase.PREVIEWING,
        preview: ImportSessionUndoPreviewResult? = null,
        pending: ImportSessionUndoRequest? = null,
        rechecking: Boolean = false,
    ): ImportSessionUndoView =
        ImportSessionUndoView(
            requestId = requestId,
            inputRef = inputRef,
            scopeEpoch = scopeEpoch,
            phase = phase,
            preview = preview,
            pending = pending,
            rechecking = rechecking,
        )

    /** The IMPORT overview with one opened session at scope epoch 3 and the given undo round. */
    private fun openedSession(
        undo: ImportSessionUndoView,
        handle: String = "session-a",
        epoch: Long = 3L,
    ): P503AppState.OverviewEmpty =
        overview(
            ImportReviewView(
                openSessionInputRef = handle,
                sessionScopeEpoch = epoch,
                sessionManagement =
                    ImportSessionManagementView(
                        openedDetailInputRef = handle,
                        detailRequestId = 1L,
                        undo = undo,
                    ),
            ),
        )

    /**
     * The keep-all-importing clause / acceptance 1: 整组「仍然导入」 is enabled only once the WHOLE counted group is on
     * screen — a card holding the first page of two can never authorize a half group — and then it
     * keeps exactly the members the core RETAINED, in the explicit selection the batch grant needs.
     */
    @Test
    fun theKeepImportActionWaitsForTheWholeGroupThenKeepsOnlyRetainedMembers() {
        val pageOneOnly = groupCardState(items = listOf(itemState("dup-1", "candidate-1")), totalCount = 2)
        val blockedHalfGroup = assertNotNull(importGroupKeepImportState(pageOneOnly.importReview))
        assertFalse(blockedHalfGroup.enabled)
        assertEquals(ImportGroupKeepImportBlock.GROUP_INCOMPLETE, blockedHalfGroup.block)
        assertEquals(1, blockedHalfGroup.retainableCount)
        // The request is REFUSED while the group is half-visible: the state is unchanged, so the
        // host launches nothing.
        assertSame(
            pageOneOnly,
            reducer.reduce(pageOneOnly, P503UiEvent.RequestImportGroupKeepImport("session-a", 0L)),
        )

        // The card's SECOND page lands (the enumeration's keyset continuation).
        val wholeGroup =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    pageOneOnly,
                    P503UiEvent.ImportGroupEnumerationPageLanded(
                        inputRef = "session-a",
                        items = listOf(groupMember("dup-2", "candidate-2")),
                        firstOrdinal = 2,
                    ),
                ),
            )
        val affordance = assertNotNull(importGroupKeepImportState(wholeGroup.importReview))
        assertTrue(affordance.enabled, affordance.block?.name.orEmpty())
        assertEquals(2, affordance.retainableCount)
        assertEquals(0, affordance.confirmedDuplicateCount)

        val authorized =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(wholeGroup, P503UiEvent.RequestImportGroupKeepImport("session-a", 0L)),
            )
        assertTrue(assertNotNull(authorized.importReview?.groupDisposition).keepImportRequested)
        // One action per session: a second tap is absorbed.
        assertSame(authorized, reducer.reduce(authorized, P503UiEvent.RequestImportGroupKeepImport("session-a", 0L)))

        val landed =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    authorized,
                    P503UiEvent.ImportDuplicateGroupDispositionResult(
                        outcomes =
                            listOf(
                                ImportDuplicateGroupItemOutcome(
                                    ImportDuplicateCandidateId("dup-1"),
                                    ImportDuplicateGroupItemResult.Reviewed(ImportDuplicateStatus.DISMISSED_LOOKALIKE),
                                ),
                                ImportDuplicateGroupItemOutcome(
                                    ImportDuplicateCandidateId("dup-2"),
                                    ImportDuplicateGroupItemResult.Rejected("SPINE_DUPLICATE_NOT_PENDING"),
                                ),
                            ),
                        rows = null,
                        decision = ImportDuplicateGroupDecision.KEEP_IMPORTING,
                        inputRef = "session-a",
                        scopeEpoch = 0L,
                    ),
                ),
            )
        val run = assertNotNull(assertNotNull(landed.importReview?.groupDisposition).keepImportRun)
        assertEquals(setOf(ImportCandidateId("candidate-1")), run.retainedCandidateIds)
        assertEquals(1, run.rejectedCount)
        assertEquals(
            setOf(ImportCandidateId("candidate-1")),
            landed.importReview?.selectedCandidateIds,
            "only the retained member is ticked",
        )
        // Being retained is not an authorization: the batch result is untouched, so the separate
        // 确认入账 grant is still ahead of any posting.
        assertNull(landed.importReview?.batchResult)
        assertTrue(importGroupKeepImportRunText(run).contains("仍需在批量确认中明确授权"))
    }

    /** Acceptance 2: a member the core already holds as a confirmed duplicate is never retained. */
    @Test
    fun aConfirmedDuplicateInTheGroupIsNeverRetainedOrTicked() {
        val confirmed =
            itemState(
                "dup-1",
                "candidate-1",
                outcome = ImportDuplicateGroupItemResult.Reviewed(ImportDuplicateStatus.CONFIRMED_DUPLICATE),
            )
        val pending = itemState("dup-2", "candidate-2", ordinal = 2)
        val state = groupCardState(items = listOf(confirmed, pending), totalCount = 2)

        val affordance = assertNotNull(importGroupKeepImportState(state.importReview))
        assertEquals(1, affordance.retainableCount, "the confirmed member is not a keep-importing target")
        assertEquals(1, affordance.confirmedDuplicateCount)
        assertTrue(affordance.enabled)

        val authorized =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(state, P503UiEvent.RequestImportGroupKeepImport("session-a", 0L)),
            )
        val landed =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    authorized,
                    P503UiEvent.ImportDuplicateGroupDispositionResult(
                        outcomes =
                            listOf(
                                // A defensive synthetic payload: even if the run reports the
                                // confirmed member, a non-retaining verdict can never tick it.
                                ImportDuplicateGroupItemOutcome(
                                    ImportDuplicateCandidateId("dup-1"),
                                    ImportDuplicateGroupItemResult.Reviewed(ImportDuplicateStatus.CONFIRMED_DUPLICATE),
                                ),
                                ImportDuplicateGroupItemOutcome(
                                    ImportDuplicateCandidateId("dup-2"),
                                    ImportDuplicateGroupItemResult.Reviewed(ImportDuplicateStatus.DISMISSED_LOOKALIKE),
                                ),
                            ),
                        rows = null,
                        decision = ImportDuplicateGroupDecision.KEEP_IMPORTING,
                        inputRef = "session-a",
                        scopeEpoch = 0L,
                    ),
                ),
            )
        val run = assertNotNull(assertNotNull(landed.importReview?.groupDisposition).keepImportRun)
        assertEquals(setOf(ImportCandidateId("candidate-2")), run.retainedCandidateIds)
        assertEquals(1, run.confirmedDuplicateCount)
        assertEquals(setOf(ImportCandidateId("candidate-2")), landed.importReview?.selectedCandidateIds)
        assertFalse(ImportCandidateId("candidate-1") in landed.importReview!!.selectedCandidateIds)
    }

    /** Acceptance 3: partial success is visible per item, and only successes are ticked. */
    @Test
    fun aPartialKeepImportKeepsEveryPerItemResultAndTicksOnlyTheSuccesses() {
        val state =
            groupCardState(
                items = listOf(itemState("dup-1", "candidate-1"), itemState("dup-2", "candidate-2", ordinal = 2)),
                totalCount = 2,
            )
        val authorized =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(state, P503UiEvent.RequestImportGroupKeepImport("session-a", 0L)),
            )
        val landed =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    authorized,
                    P503UiEvent.ImportDuplicateGroupDispositionResult(
                        outcomes =
                            listOf(
                                ImportDuplicateGroupItemOutcome(
                                    ImportDuplicateCandidateId("dup-1"),
                                    ImportDuplicateGroupItemResult.Rejected("SPINE_DUPLICATE_STALE_FINGERPRINT"),
                                ),
                                ImportDuplicateGroupItemOutcome(
                                    ImportDuplicateCandidateId("dup-2"),
                                    ImportDuplicateGroupItemResult.Reviewed(ImportDuplicateStatus.CONFIRMED_DISTINCT),
                                ),
                            ),
                        rows = null,
                        decision = ImportDuplicateGroupDecision.KEEP_IMPORTING,
                        inputRef = "session-a",
                        scopeEpoch = 0L,
                    ),
                ),
            )
        val page = assertNotNull(landed.importReview?.groupDisposition)
        // Both per-item results are retained on the card (visible partial success).
        assertEquals(
            ImportDuplicateGroupItemResult.Rejected("SPINE_DUPLICATE_STALE_FINGERPRINT"),
            page.items.first { it.item.duplicateCandidateId.value == "dup-1" }.outcome,
        )
        assertEquals(
            ImportDuplicateGroupItemResult.Reviewed(ImportDuplicateStatus.CONFIRMED_DISTINCT),
            page.items.first { it.item.duplicateCandidateId.value == "dup-2" }.outcome,
        )
        assertEquals(setOf(ImportCandidateId("candidate-2")), page.keepImportRun?.retainedCandidateIds)
        assertEquals(1, page.keepImportRun?.rejectedCount)
        assertEquals(setOf(ImportCandidateId("candidate-2")), landed.importReview?.selectedCandidateIds)
    }

    /** Acceptance 4: a keep-importing landing for another session or an earlier visit is absorbed. */
    @Test
    fun aKeepImportLandingFromAnotherSessionOrEarlierEpochIsAbsorbed() {
        val state =
            groupCardState(
                items = listOf(itemState("dup-1", "candidate-1")),
                totalCount = 1,
                scopeEpoch = 2L,
            )
        val authorized =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(state, P503UiEvent.RequestImportGroupKeepImport("session-a", 2L)),
            )
        val outcomes =
            listOf(
                ImportDuplicateGroupItemOutcome(
                    ImportDuplicateCandidateId("dup-1"),
                    ImportDuplicateGroupItemResult.Reviewed(ImportDuplicateStatus.DISMISSED_LOOKALIKE),
                ),
            )

        // Another session's run.
        assertSame(
            authorized,
            reducer.reduce(
                authorized,
                P503UiEvent.ImportDuplicateGroupDispositionResult(
                    outcomes = outcomes,
                    rows = null,
                    decision = ImportDuplicateGroupDecision.KEEP_IMPORTING,
                    inputRef = "session-b",
                    scopeEpoch = 2L,
                ),
            ),
        )
        // The same session, but an EARLIER visit's epoch (the A→B→A rule).
        assertSame(
            authorized,
            reducer.reduce(
                authorized,
                P503UiEvent.ImportDuplicateGroupDispositionResult(
                    outcomes = outcomes,
                    rows = null,
                    decision = ImportDuplicateGroupDecision.KEEP_IMPORTING,
                    inputRef = "session-a",
                    scopeEpoch = 1L,
                ),
            ),
        )
        // A request for another session, or for a stale epoch, is refused outright.
        assertSame(authorized, reducer.reduce(authorized, P503UiEvent.RequestImportGroupKeepImport("session-b", 2L)))
        assertSame(authorized, reducer.reduce(authorized, P503UiEvent.RequestImportGroupKeepImport("session-a", 1L)))

        // The CURRENT binding lands.
        val landed =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    authorized,
                    P503UiEvent.ImportDuplicateGroupDispositionResult(
                        outcomes = outcomes,
                        rows = null,
                        decision = ImportDuplicateGroupDecision.KEEP_IMPORTING,
                        inputRef = "session-a",
                        scopeEpoch = 2L,
                    ),
                ),
            )
        assertEquals(
            setOf(ImportCandidateId("candidate-1")),
            assertNotNull(landed.importReview?.groupDisposition).keepImportRun?.retainedCandidateIds,
        )
    }

    /** No card open: there is no affordance at all (never a dead action). */
    @Test
    fun theKeepImportAffordanceExistsOnlyWhileTheGroupCardIsOpen() {
        assertNull(importGroupKeepImportState(null))
        assertNull(importGroupKeepImportState(ImportReviewView()))
        assertNull(importGroupKeepImportState(overview(view()).importReview))
        ImportGroupKeepImportBlock.entries.forEach { block ->
            assertTrue(importGroupKeepImportBlockText(block).isNotEmpty(), block.name)
        }
    }

    /**
     * The keep-all-importing binding rule: the session the group card acts on is the EXPLICITLY OPENED handle,
     * and only without one does the last pick in this process apply. A restored session (no
     * `lastIntakeSession` after a restart) is therefore actionable through the management entry.
     */
    @Test
    fun theActiveSessionIsTheOpenedHandleAndOtherwiseTheLastPick() {
        val lastPick =
            ImportIntakeSessionSummary(
                displayName = "synthetic-bill.csv",
                inputRef = "pick-handle-9",
                outcome = ImportIntakePipelineOutcome.ReadExceedsLimit(17_000_000L),
            )
        assertNull(activeImportSessionInputRef(ImportReviewView()))
        assertEquals(
            "pick-handle-9",
            activeImportSessionInputRef(ImportReviewView(lastIntakeSession = lastPick)),
        )
        assertEquals(
            "session-a",
            activeImportSessionInputRef(
                ImportReviewView(lastIntakeSession = lastPick).copy(openSessionInputRef = "session-a"),
            ),
            "the explicitly opened session wins over the last pick",
        )
    }

    /**
     * The tap/round gates the host relies on, pinned where they are decided.
     *
     * `keepImportIntentId` is what makes "this tap was authorized" observable: a marker left true by
     * an earlier attempt keeps the id, so a second tap can neither queue a second round nor be read
     * as a fresh grant; and a landing for another id is absorbed instead of advancing the card. The
     * round gate then refuses to REVIEW or LAND on a graph that is not the one captured at the tap
     * (ledger switch / reopen between the tap and the lease).
     */
    @Test
    fun aKeepImportIntentMustAdvanceAndOnlyTheTapsGraphMayReviewAndLand() {
        val state =
            groupCardState(
                items = listOf(itemState("dup-1", "candidate-1"), itemState("dup-2", "candidate-2", ordinal = 2)),
                totalCount = 2,
                scopeEpoch = 0L,
            )
        val before = assertNotNull(state.importReview?.groupDisposition).keepImportIntentId

        val authorized =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(state, P503UiEvent.RequestImportGroupKeepImport("session-a", 0L)),
            )
        val afterAuthorization = assertNotNull(authorized.importReview?.groupDisposition)
        assertTrue(afterAuthorization.keepImportRequested)
        assertEquals(before + 1L, afterAuthorization.keepImportIntentId, "one authorization, one new intent id")

        // Same tap / duplicate evaluation: the card already holds an intent, so nothing advances.
        val secondTap =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(authorized, P503UiEvent.RequestImportGroupKeepImport("session-a", 0L)),
            )
        assertEquals(
            afterAuthorization.keepImportIntentId,
            assertNotNull(secondTap.importReview?.groupDisposition).keepImportIntentId,
            "a second tap can never queue another round",
        )

        // A landing that names an EARLIER intent than the authorized one is absorbed.
        val outcomes =
            listOf(
                ImportDuplicateGroupItemOutcome(
                    ImportDuplicateCandidateId("dup-1"),
                    ImportDuplicateGroupItemResult.Reviewed(ImportDuplicateStatus.DISMISSED_LOOKALIKE),
                ),
            )
        assertSame(
            secondTap,
            reducer.reduce(
                secondTap,
                P503UiEvent.ImportDuplicateGroupDispositionResult(
                    outcomes = outcomes,
                    rows = null,
                    decision = ImportDuplicateGroupDecision.KEEP_IMPORTING,
                    inputRef = "session-a",
                    scopeEpoch = 0L,
                    keepImportIntentId = before,
                ),
            ),
        )

        // The authorized intent lands and records the id it ran under.
        val landed =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    secondTap,
                    P503UiEvent.ImportDuplicateGroupDispositionResult(
                        outcomes = outcomes,
                        rows = null,
                        decision = ImportDuplicateGroupDecision.KEEP_IMPORTING,
                        inputRef = "session-a",
                        scopeEpoch = 0L,
                        keepImportIntentId = afterAuthorization.keepImportIntentId,
                    ),
                ),
            )
        val run = assertNotNull(assertNotNull(landed.importReview?.groupDisposition).keepImportRun)
        assertEquals(afterAuthorization.keepImportIntentId, run.intentId)
        assertEquals(setOf(ImportCandidateId("candidate-1")), run.retainedCandidateIds)

        // The graph gate itself (the host calls this at the lease entry AND on the landing hop): a
        // tap captured on generation 1 may neither review nor land on generation 2.
        assertTrue(importGroupKeepImportRoundLands(1, 1))
        assertFalse(importGroupKeepImportRoundLands(1, 2), "a reopen between the tap and the lease voided the click")
        assertFalse(importGroupKeepImportRoundLands(null, 1), "a tap taken before Ready has no graph")
        assertFalse(importGroupKeepImportRoundLands(1, null))
    }

    // ------------------------------------------------- persisted keep-import selection (D-372 batch 5)

    /** Records every selection write the keep-import seam issues, in order. */
    private class RecordingSelectionPort : ImportSessionSelectionPort {
        val calls = mutableListOf<Triple<String, Int, Boolean>>()

        override fun readSelection(
            ledgerId: LedgerId,
            inputRef: String,
            recordOrdinal: Int,
        ): ImportSessionSelectionRecord? = null

        override fun recordSelection(
            ledgerId: LedgerId,
            inputRef: String,
            recordOrdinal: Int,
            selected: Boolean,
        ): ImportSessionSelectionWriteResult {
            calls += Triple(inputRef, recordOrdinal, selected)
            return ImportSessionSelectionWriteResult.Recorded(selected)
        }
    }

    /**
     * D-372 batch 5 acceptance 1: the keep-import host persists EXACTLY the retained members' explicit
     * selection, each keyed by the member's session record ordinal. The `@Composable` host has no
     * JVM harness (the `importPickDecisionEvent` precedent), so the order-sensitive write decision
     * lives in [recordImportGroupKeepImportSelection] and is pinned here through a recording port;
     * the host calls the same seam once per item inside its sequential review loop
     * (`P503App.kt` `confirmImportGroupKeepImport`).
     *
     * The vector covers both retaining verdicts, a typed rejection, a CONFIRMED_DUPLICATE reviewed
     * verdict, and a retained member with no ordinal (a legacy source-only row): only the two
     * retained members that carry an ordinal are written, each `selected = true`.
     */
    @Test
    fun aKeepImportLandingPersistsOnlyTheRetainedMembersSelection() {
        val port = RecordingSelectionPort()
        val retainedDismissed = groupMember("dup-1", "candidate-1").copy(sessionRecordOrdinal = 2)
        val retainedDistinct = groupMember("dup-2", "candidate-2").copy(sessionRecordOrdinal = 5)
        val rejected = groupMember("dup-3", "candidate-3").copy(sessionRecordOrdinal = 7)
        val confirmedDuplicate = groupMember("dup-4", "candidate-4").copy(sessionRecordOrdinal = 9)
        val noOrdinal = groupMember("dup-5", "candidate-5")
        val outcomes =
            mapOf(
                "dup-1" to ImportDuplicateGroupItemResult.Reviewed(ImportDuplicateStatus.DISMISSED_LOOKALIKE),
                "dup-2" to ImportDuplicateGroupItemResult.Reviewed(ImportDuplicateStatus.CONFIRMED_DISTINCT),
                "dup-3" to ImportDuplicateGroupItemResult.Rejected("SPINE_DUPLICATE_STALE_FINGERPRINT"),
                "dup-4" to ImportDuplicateGroupItemResult.Reviewed(ImportDuplicateStatus.CONFIRMED_DUPLICATE),
                "dup-5" to ImportDuplicateGroupItemResult.Reviewed(ImportDuplicateStatus.DISMISSED_LOOKALIKE),
            )
        listOf(retainedDismissed, retainedDistinct, rejected, confirmedDuplicate, noOrdinal).forEach { item ->
            val result = assertNotNull(outcomes[item.duplicateCandidateId.value])
            recordImportGroupKeepImportSelection(item, result) { ordinal, selected ->
                port.recordSelection(ledgerId, "session-a", ordinal, selected)
            }
        }

        assertEquals(
            listOf(Triple("session-a", 2, true), Triple("session-a", 5, true)),
            port.calls,
            "only retained members with an ordinal are written, every one explicitly selected",
        )
    }

    /**
     * D-372 batch 5 acceptance 2: after a reopen the retained member is still ticked, because the
     * explicit override — not its intake default — drives the review page's default selection and
     * the list seeding. The row's status is the keep-import landing's `DISMISSED_LOOKALIKE`, whose
     * intake default is unselected.
     */
    @Test
    fun aReopenedKeepImportMemberStaysTickedFromItsPersistedOverride() {
        val reopened =
            row("candidate-1", "session-a").copy(
                duplicateStatus = ImportDuplicateStatus.DISMISSED_LOOKALIKE,
                sessionDefaultSelected = false,
                sessionSelectedOverride = true,
                sessionRecordOrdinal = 3,
            )

        assertTrue(
            importReviewRowSelectedByDefault(reopened),
            "the explicit override, not the intake default, decides the reopened row",
        )
        val landed =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    overview(view()),
                    P503UiEvent.ImportReviewResult(ImportReviewRowsResult.Rows(listOf(reopened))),
                ),
            )
        assertEquals(
            setOf(reopened.candidateId),
            landed.importReview?.selectedCandidateIds,
            "the reopened list seeds the retained member from its persisted override",
        )

        // Without the persisted override the same retained member reopens unticked: that is the
        // state the batch-5 write prevents.
        assertFalse(importReviewRowSelectedByDefault(reopened.copy(sessionSelectedOverride = null)))
    }

    // ------------------------------------------------- opening one session = the filter

    @Test
    fun openingOneSessionFiltersTheListAndDropsThePreviousScopesView() {
        val state =
            overview(
                view(
                    rows = listOf(row("candidate-a", "session-a"), row("candidate-b", "session-b")),
                ),
            )

        val opened =
            assertIs<P503AppState.OverviewEmpty>(reducer.reduce(state, P503UiEvent.OpenImportSession("session-a")))
        val view = assertNotNull(opened.importReview)
        assertEquals("session-a", view.openSessionInputRef)
        assertEquals(emptyList(), view.rows, "the previous scope's rows must not survive the switch")
        assertNull(view.nextAfterCandidateId)
        assertEquals(emptySet(), view.selectedCandidateIds)

        val landed =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    opened,
                    P503UiEvent.ImportReviewResult(
                        ImportReviewRowsResult.Rows(listOf(row("candidate-a", "session-a"))),
                        scope = ImportReviewScope.Session("session-a"),
                    ),
                ),
            )
        assertEquals(listOf("candidate-a"), landed.importReview?.rows?.map { it.candidateId.value })
    }

    @Test
    fun aPageReadUnderAnotherScopeIsAbsorbed() {
        val filtered = filteredTo("session-a", listOf(row("candidate-a", "session-a")))

        val otherSession =
            reducer.reduce(
                filtered,
                P503UiEvent.ImportReviewResult(
                    ImportReviewRowsResult.Rows(listOf(row("candidate-b", "session-b"))),
                    scope = ImportReviewScope.Session("session-b"),
                ),
            )
        assertSame(filtered, otherSession, "another session's page must not repopulate a filtered list")

        val wholeLedger =
            reducer.reduce(
                filtered,
                P503UiEvent.ImportReviewResult(
                    ImportReviewRowsResult.Rows(listOf(row("candidate-b", "session-b"))),
                    scope = ImportReviewScope.All,
                ),
            )
        assertSame(filtered, wholeLedger, "the ledger-wide page must not repopulate a filtered list")

        val lateAppend =
            reducer.reduce(
                filtered,
                P503UiEvent.AppendImportReviewPage(
                    com.unifiedledger.application.ImportReviewRowsPageResult.Page(
                        rows = listOf(row("candidate-b", "session-b")),
                        nextAfterCandidateId = "candidate-b",
                    ),
                    scope = ImportReviewScope.Session("session-b"),
                ),
            )
        assertSame(filtered, lateAppend, "a continuation page of another scope must not be appended")
    }

    @Test
    fun onlyTheExplicitBackToAllLeavesTheFilter() {
        val filtered = filteredTo("session-a", listOf(row("candidate-a", "session-a")))
        // A successful landing for the SAME scope keeps the filter.
        val sameScope =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    filtered,
                    P503UiEvent.ImportReviewResult(
                        ImportReviewRowsResult.Rows(listOf(row("candidate-a2", "session-a"))),
                        nextAfterCandidateId = "candidate-a2",
                        scope = ImportReviewScope.Session("session-a"),
                    ),
                ),
            )
        assertEquals("session-a", sameScope.importReview?.openSessionInputRef)

        val back =
            assertIs<P503AppState.OverviewEmpty>(reducer.reduce(sameScope, P503UiEvent.ReturnToAllImportSessions))
        val view = assertNotNull(back.importReview)
        assertNull(view.openSessionInputRef, "切回全部 is the one explicit exit")
        assertEquals(emptyList(), view.rows)
        assertNull(view.nextAfterCandidateId)

        val ledgerWide =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    back,
                    P503UiEvent.ImportReviewResult(
                        ImportReviewRowsResult.Rows(listOf(row("candidate-a", "session-a"), row("candidate-b", "session-b"))),
                        scope = ImportReviewScope.All,
                    ),
                ),
            )
        assertEquals(2, ledgerWide.importReview?.rows?.size)
    }

    @Test
    fun twoSessionsNeverMixRowsAcrossSwitchAndLatePage() {
        val openedA =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    overview(view(rows = emptyList())),
                    P503UiEvent.OpenImportSession("session-a"),
                ),
            )
        val landedA =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    openedA,
                    P503UiEvent.ImportReviewResult(
                        ImportReviewRowsResult.Rows(listOf(row("candidate-a", "session-a"))),
                        scope = scopeA,
                    ),
                ),
            )
        val openedB = assertIs<P503AppState.OverviewEmpty>(reducer.reduce(landedA, P503UiEvent.OpenImportSession("session-b")))
        val landedB =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    openedB,
                    P503UiEvent.ImportReviewResult(
                        ImportReviewRowsResult.Rows(listOf(row("candidate-b", "session-b"))),
                        scope = ImportReviewScope.Session("session-b"),
                    ),
                ),
            )
        assertEquals(listOf("candidate-b"), landedB.importReview?.rows?.map { it.candidateId.value })

        // The append that was still in flight for session A arrives now: absorbed.
        val lateAppend =
            reducer.reduce(
                landedB,
                P503UiEvent.AppendImportReviewPage(
                    com.unifiedledger.application.ImportReviewRowsPageResult.Page(
                        rows = listOf(row("candidate-a2", "session-a")),
                        nextAfterCandidateId = null,
                    ),
                    scope = scopeA,
                ),
            )
        assertSame(landedB, lateAppend)
        assertEquals(listOf("candidate-b"), landedB.importReview?.rows?.map { it.candidateId.value })

        // A genuine continuation for session B appends.
        val appendB =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    landedB,
                    P503UiEvent.AppendImportReviewPage(
                        com.unifiedledger.application.ImportReviewRowsPageResult.Page(
                            rows = listOf(row("candidate-b2", "session-b")),
                            nextAfterCandidateId = null,
                        ),
                        scope = ImportReviewScope.Session("session-b"),
                    ),
                ),
            )
        assertEquals(
            listOf("candidate-b", "candidate-b2"),
            appendB.importReview?.rows?.map { it.candidateId.value },
        )
    }

    /**
     * The A→B→A race the scope VALUE cannot see: re-entering the same session makes the abandoned
     * visit's scope compare equal again. The epoch is what separates the two visits, so the first
     * visit's late page — and its late next page, whose cursor would otherwise move the new visit's
     * resume point — land nowhere.
     */
    @Test
    fun aPageFromAnEarlierVisitToTheSameSessionIsAbsorbed() {
        val openedFirst =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(overview(view()), P503UiEvent.OpenImportSession("session-a")),
            )
        val firstEpoch = assertNotNull(openedFirst.importReview).sessionScopeEpoch
        val landedFirst =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    openedFirst,
                    P503UiEvent.ImportReviewResult(
                        ImportReviewRowsResult.Rows(listOf(row("candidate-a", "session-a"))),
                        nextAfterCandidateId = "candidate-a",
                        scope = scopeA,
                        scopeEpoch = firstEpoch,
                    ),
                ),
            )
        assertEquals("candidate-a", landedFirst.importReview?.nextAfterCandidateId)

        val openedB = assertIs<P503AppState.OverviewEmpty>(reducer.reduce(landedFirst, P503UiEvent.OpenImportSession("session-b")))
        val openedAgain =
            assertIs<P503AppState.OverviewEmpty>(reducer.reduce(openedB, P503UiEvent.OpenImportSession("session-a")))
        val secondEpoch = assertNotNull(openedAgain.importReview).sessionScopeEpoch
        assertTrue(secondEpoch > firstEpoch, "every scope entry advances the epoch: $firstEpoch -> $secondEpoch")

        val newVisit =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    openedAgain,
                    P503UiEvent.ImportReviewResult(
                        ImportReviewRowsResult.Rows(listOf(row("candidate-a", "session-a"))),
                        nextAfterCandidateId = "fresh-cursor",
                        scope = scopeA,
                        scopeEpoch = secondEpoch,
                    ),
                ),
            )

        // The abandoned visit's first page (same scope, older epoch) is absorbed.
        val stalePage =
            reducer.reduce(
                newVisit,
                P503UiEvent.ImportReviewResult(
                    ImportReviewRowsResult.Rows(listOf(row("candidate-stale", "session-a"))),
                    nextAfterCandidateId = "stale-cursor",
                    scope = scopeA,
                    scopeEpoch = firstEpoch,
                ),
            )
        assertSame(newVisit, stalePage)

        // …and so is its late NEXT page, so the new visit keeps its own rows and resume point.
        val staleAppend =
            reducer.reduce(
                newVisit,
                P503UiEvent.AppendImportReviewPage(
                    com.unifiedledger.application.ImportReviewRowsPageResult.Page(
                        rows = listOf(row("candidate-stale", "session-a")),
                        nextAfterCandidateId = "stale-cursor",
                    ),
                    scope = scopeA,
                    scopeEpoch = firstEpoch,
                ),
            )
        assertSame(newVisit, staleAppend)
        assertEquals(listOf("candidate-a"), newVisit.importReview?.rows?.map { it.candidateId.value })
        assertEquals("fresh-cursor", newVisit.importReview?.nextAfterCandidateId)
    }

    @Test
    fun thePostConfirmWindowRefreshOfAnotherScopeIsAbsorbed() {
        val filtered = filteredTo("session-a", listOf(row("candidate-a", "session-a")))
        val lateRefresh =
            reducer.reduce(
                filtered,
                P503UiEvent.ImportReviewResult(
                    ImportReviewRowsResult.Rows(listOf(row("candidate-b", "session-b"))),
                    nextAfterCandidateId = "candidate-b",
                    scope = ImportReviewScope.Session("session-b"),
                ),
            )
        assertSame(filtered, lateRefresh)

        val ownedRefresh =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    filtered,
                    P503UiEvent.ImportReviewResult(
                        ImportReviewRowsResult.Rows(listOf(row("candidate-a", "session-a"))),
                        nextAfterCandidateId = "candidate-a",
                        scope = ImportReviewScope.Session("session-a"),
                    ),
                ),
            )
        assertEquals("candidate-a", ownedRefresh.importReview?.nextAfterCandidateId)
    }

    // ------------------------------------------------- reopened session: authority, no grant

    @Test
    fun reopeningAConfirmedSessionReportsAuthorityAndPreChecksNothing() {
        val recovery =
            recovery(
                items =
                    listOf(
                        item(0, confirmedTransactionId = "transaction-confirmed"),
                        item(1),
                    ),
            )
        val filtered = filteredTo("session-a", listOf(row("candidate-a", "session-a")))

        val openedManagement =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    filtered,
                    P503UiEvent.OpenImportSessionManagement,
                ),
            )
        val detailRound = assertNotNull(openedManagement.importReview?.sessionManagement).detailRequestId
        val withHandle =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    openedManagement,
                    P503UiEvent.OpenImportSession("session-a"),
                ),
            )
        val round = assertNotNull(withHandle.importReview?.sessionManagement).detailRequestId
        assertTrue(round >= detailRound)

        val landed =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    withHandle,
                    P503UiEvent.ImportSessionDetailLanded(
                        requestId = round,
                        inputRef = "session-a",
                        load = ImportSessionDetailLoad.Found(ImportSessionDetail.Recorded(recovery)),
                    ),
                ),
            )
        val management = assertNotNull(landed.importReview?.sessionManagement)
        assertEquals(ImportSessionDetail.Recorded(recovery), management.openedDetail)

        val lines = importSessionDetailLines(ImportSessionDetail.Recorded(recovery))
        assertTrue(lines.any { it.contains("已入账 1 条") }, lines.toString())
        assertTrue(lines.any { it.contains("待明确授权 1 条") }, lines.toString())
        assertTrue(lines.any { it.contains("重开不会自动入账") }, lines.toString())
        assertEquals(1, recovery.confirmedCount)
        assertEquals(1, recovery.awaitingAuthorizationCount)

        // The reopen authorised nothing: no row arrives pre-checked and no selection was seeded.
        assertEquals(emptySet(), landed.importReview?.selectedCandidateIds)
        assertNull(landed.importReview?.seedingSessionInputRef)
    }

    @Test
    fun aRowThatNeverBecameAPostingIsNeitherRecordedNorAwaitingAuthorization() {
        val recovery =
            recovery(
                items =
                    listOf(
                        item(0),
                        item(1, disposition = ImportSessionItemDisposition.PARSER_REJECTED, selected = false),
                        item(2, disposition = ImportSessionItemDisposition.INTAKE_FAILED, selected = false),
                        item(3, disposition = ImportSessionItemDisposition.SKIPPED_NO_FUNDS, selected = false),
                    ),
            )
        assertEquals(0, recovery.confirmedCount)
        assertEquals(1, recovery.awaitingAuthorizationCount)
        val lines = importSessionDetailLines(ImportSessionDetail.Recorded(recovery))
        assertTrue(lines.any { it.contains("已入账 0 条") }, lines.toString())
        assertTrue(lines.any { it.contains("待明确授权 1 条") }, lines.toString())
        assertTrue(lines.any { it.contains("不会入账 3 条") }, lines.toString())
    }

    @Test
    fun aHeaderLessSessionViewClaimsNoTotalAndNeverLooksComplete() {
        val aggregated =
            ImportSessionDetail.Aggregated(
                inputRef = "session-legacy",
                items =
                    listOf(
                        item(0, confirmedTransactionId = "transaction-confirmed"),
                    ),
                unprovenRows = listOf(ImportSessionUnprovenRow(recordOrdinal = 1, sourceId = "source-1")),
            )
        val lines = importSessionDetailLines(aggregated)
        assertTrue(lines.any { it.contains("无会话表头") }, lines.toString())
        assertTrue(lines.any { it.contains("解析物理行总数未知") }, lines.toString())
        assertTrue(lines.any { it.contains("不声称完整") }, lines.toString())
        assertTrue(lines.any { it.contains("无法证明 1 条") }, lines.toString())
        assertFalse(lines.any { it.contains("全部物理行已知或可证明") }, lines.toString())

        val headerlessItem = listItem("session-legacy", headerBacked = false)
        val itemLines = importSessionListItemLines(headerlessItem)
        assertEquals(2, itemLines.size)
        assertFalse(itemLines.joinToString().contains("session-legacy"))
        assertFalse(itemLines.joinToString().contains("T00:00"))
        val technicalLines = importSessionListItemTechnicalLines(headerlessItem)
        assertTrue(technicalLines.any { it.contains("无会话表头") }, technicalLines.toString())
        assertTrue(technicalLines.any { it.contains("仅显示已提交来源行 2 条") }, technicalLines.toString())
        assertFalse(itemLines.any { it.contains("创建于") }, itemLines.toString())
    }

    // ------------------------------------------------------------- management list paging

    @Test
    fun managementPagingUsesItsRoundTokenAndNeverAppendsALatePage() {
        val opened =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(overview(view()), P503UiEvent.OpenImportSessionManagement),
            )
        val requestId = assertNotNull(opened.importReview?.sessionManagement).requestId

        // A page from an earlier round (the panel was opened twice) is a late page: absorbed.
        val staleRound =
            reducer.reduce(
                opened,
                P503UiEvent.ImportSessionsLanded(requestId = requestId - 1L, load = pageLoad("session-a"), append = false),
            )
        assertSame(opened, staleRound)

        val firstPage =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    opened,
                    P503UiEvent.ImportSessionsLanded(requestId = requestId, load = pageLoad("session-a", next = "session-a"), append = false),
                ),
            )
        assertEquals(listOf("session-a"), assertNotNull(firstPage.importReview?.sessionManagement).sessions.map { it.inputRef })

        val appended =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    firstPage,
                    P503UiEvent.ImportSessionsLanded(
                        requestId = requestId,
                        load = pageLoad("session-a", "session-b", next = null),
                        append = true,
                    ),
                ),
            )
        val afterAppend = assertNotNull(appended.importReview?.sessionManagement)
        assertEquals(listOf("session-a", "session-b"), afterAppend.sessions.map { it.inputRef })
        assertNull(afterAppend.nextAfterInputRef, "a short page is the end of the list")
    }

    @Test
    fun aFailedManagementReadKeepsItsRowsAndOffersAVisibleRetry() {
        val opened =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(overview(view()), P503UiEvent.OpenImportSessionManagement),
            )
        val requestId = assertNotNull(opened.importReview?.sessionManagement).requestId
        val landed =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    opened,
                    P503UiEvent.ImportSessionsLanded(requestId, pageLoad("session-a", next = "session-a"), append = false),
                ),
            )

        val failed =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    landed,
                    P503UiEvent.ImportSessionsLanded(requestId, ImportSessionPageLoad.Unavailable, append = true),
                ),
            )
        val management = assertNotNull(failed.importReview?.sessionManagement)
        assertEquals(listOf("session-a"), management.sessions.map { it.inputRef })
        assertEquals("session-a", management.nextAfterInputRef)
        assertEquals(ImportSessionManagementNotice.ListReadFailed, management.notice)
        val retryCopy = importSessionManagementNoticeText(ImportSessionManagementNotice.ListReadFailed)
        assertTrue(retryCopy.contains("请重试"), retryCopy)

        // 刷新会话 starts a new round and keeps the rows already read (读失败不篡改).
        val refreshed =
            assertIs<P503AppState.OverviewEmpty>(reducer.reduce(failed, P503UiEvent.RefreshImportSessions))
        val refreshedManagement = assertNotNull(refreshed.importReview?.sessionManagement)
        assertEquals(requestId + 1L, refreshedManagement.requestId)
        assertEquals(listOf("session-a"), refreshedManagement.sessions.map { it.inputRef })
        assertNull(refreshedManagement.notice)
    }

    @Test
    fun aDetailLandingIsMatchedOnItsRoundAndItsHandle() {
        val opened =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(overview(view()), P503UiEvent.OpenImportSessionManagement),
            )
        val withHandle =
            assertIs<P503AppState.OverviewEmpty>(reducer.reduce(opened, P503UiEvent.OpenImportSession("session-a")))
        val management = assertNotNull(withHandle.importReview?.sessionManagement)
        val round = management.detailRequestId
        val recorded = ImportSessionDetail.Recorded(recovery(items = listOf(item(0))))

        val otherHandle =
            reducer.reduce(
                withHandle,
                P503UiEvent.ImportSessionDetailLanded(round, "session-b", ImportSessionDetailLoad.Found(recorded)),
            )
        assertSame(withHandle, otherHandle, "counts read for another handle must never be shown as this one's")

        val staleRound =
            reducer.reduce(
                withHandle,
                P503UiEvent.ImportSessionDetailLanded(round - 1L, "session-a", ImportSessionDetailLoad.Found(recorded)),
            )
        assertSame(withHandle, staleRound)

        val landed =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    withHandle,
                    P503UiEvent.ImportSessionDetailLanded(round, "session-a", ImportSessionDetailLoad.Found(recorded)),
                ),
            )
        assertEquals(recorded, assertNotNull(landed.importReview?.sessionManagement).openedDetail)

        val absent =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    withHandle,
                    P503UiEvent.ImportSessionDetailLanded(round, "session-a", ImportSessionDetailLoad.Absent),
                ),
            )
        val absentManagement = assertNotNull(absent.importReview?.sessionManagement)
        assertEquals(ImportSessionManagementNotice.NotFound, absentManagement.notice)
        assertNull(absentManagement.openedDetail, "an absent handle is 未找到, never an empty session")
    }

    @Test
    fun closingThePanelKeepsTheSessionFilter() {
        val filtered =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    overview(view(rows = listOf(row("candidate-a", "session-a")))),
                    P503UiEvent.OpenImportSessionManagement,
                ),
            )
        val withHandle =
            assertIs<P503AppState.OverviewEmpty>(reducer.reduce(filtered, P503UiEvent.OpenImportSession("session-a")))
        val closed =
            assertIs<P503AppState.OverviewEmpty>(reducer.reduce(withHandle, P503UiEvent.CloseImportSessionManagement))
        assertNull(closed.importReview?.sessionManagement)
        assertEquals("session-a", closed.importReview?.openSessionInputRef, "closing the list is not leaving the filter")
    }

    @Test
    fun everyManagementEventIsAbsorbedOnASurfaceThatIsNotTheImportList() {
        val ready = P503AppState.Ready()
        val events =
            listOf(
                P503UiEvent.OpenImportSessionManagement,
                P503UiEvent.CloseImportSessionManagement,
                P503UiEvent.RefreshImportSessions,
                P503UiEvent.ImportSessionsLanded(1L, pageLoad("session-a"), append = false),
                P503UiEvent.OpenImportSession("session-a"),
                P503UiEvent.ReturnToAllImportSessions,
                P503UiEvent.ImportSessionDetailLanded(1L, "session-a", ImportSessionDetailLoad.Absent),
                // D-372 batch 5: the whole-batch undo family belongs to the same IMPORT surface.
                P503UiEvent.RequestImportSessionUndoPreview("session-a"),
                P503UiEvent.ImportSessionUndoPreviewLanded(1L, "session-a", 0L, ImportSessionUndoPreviewLoad.Unavailable),
                P503UiEvent.AuthorizeImportSessionUndo(undoRequest()),
                P503UiEvent.RecheckImportSessionUndo,
                P503UiEvent.ImportSessionUndoCommitted("undo-request-1", "session-a", 0L, ImportSessionUndoCommitLoad.NotRun),
            )
        events.forEach { event -> assertSame(ready, reducer.reduce(ready, event), "absorbed: $event") }
    }

    // ------------------------------------------------- session undo: gate, freeze, replay (D-372 b5)

    @Test
    fun aBlockedOrEmptyPreviewCannotAuthorizeAnyWrite() {
        val members = listOf(undoMember("candidate-a"), undoMember("candidate-b"))
        val blocked =
            openedSession(
                undoView(
                    phase = ImportSessionUndoPhase.BLOCKED,
                    preview =
                        availablePreview(
                            members = members,
                            blocks = listOf(ImportSessionUndoBlock(ImportSessionUndoBlockKind.LATER_VERSION, candidateId = "candidate-b")),
                        ),
                ),
            )
        val blockedUndo = blocked.importReview?.sessionManagement?.undo
        assertFalse(importSessionUndoAuthorizationAllowed(blockedUndo, "session-a"))
        assertSame(
            blocked,
            reducer.reduce(blocked, P503UiEvent.AuthorizeImportSessionUndo(undoRequest(members = members))),
            "a blocked preview must absorb the authorization (zero execute)",
        )
        assertNull(
            blocked.importReview
                ?.sessionManagement
                ?.undo
                ?.pending,
        )

        val emptyMembers = openedSession(undoView(phase = ImportSessionUndoPhase.READY, preview = availablePreview(members = emptyList())))
        assertFalse(importSessionUndoAuthorizationAllowed(emptyMembers.importReview?.sessionManagement?.undo, "session-a"))
        assertSame(
            emptyMembers,
            reducer.reduce(emptyMembers, P503UiEvent.AuthorizeImportSessionUndo(undoRequest(members = emptyList()))),
            "an empty member set can never be authorized",
        )

        val otherScope = openedSession(undoView(phase = ImportSessionUndoPhase.READY, preview = availablePreview(scopeId = "session-b")))
        assertFalse(
            importSessionUndoAuthorizationAllowed(otherScope.importReview?.sessionManagement?.undo, "session-a"),
            "the preview must name the opened handle, not just any scope",
        )

        val ready = openedSession(undoView(phase = ImportSessionUndoPhase.READY, preview = availablePreview()))
        assertTrue(importSessionUndoAuthorizationAllowed(ready.importReview?.sessionManagement?.undo, "session-a"))
    }

    @Test
    fun previewAndCommitLandingsAreBoundToRoundHandleAndEpoch() {
        val previewing = openedSession(undoView(requestId = 1L))
        val landing = ImportSessionUndoPreviewLoad.Result(availablePreview())

        // A→B→A: the same handle at an earlier epoch is a DIFFERENT visit and must not land.
        assertSame(
            previewing,
            reducer.reduce(previewing, P503UiEvent.ImportSessionUndoPreviewLanded(1L, "session-a", 2L, landing)),
        )
        assertSame(
            previewing,
            reducer.reduce(previewing, P503UiEvent.ImportSessionUndoPreviewLanded(2L, "session-a", 3L, landing)),
            "a preview for another round is a late round",
        )
        assertSame(
            previewing,
            reducer.reduce(previewing, P503UiEvent.ImportSessionUndoPreviewLanded(1L, "session-b", 3L, landing)),
            "a preview for another handle can never authorize this opened session",
        )

        val readied =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(previewing, P503UiEvent.ImportSessionUndoPreviewLanded(1L, "session-a", 3L, landing)),
            )
        assertEquals(
            ImportSessionUndoPhase.READY,
            readied.importReview
                ?.sessionManagement
                ?.undo
                ?.phase,
        )

        val request = undoRequest()
        val submitting =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(readied, P503UiEvent.AuthorizeImportSessionUndo(request)),
            )
        assertEquals(
            ImportSessionUndoPhase.SUBMITTING,
            submitting.importReview
                ?.sessionManagement
                ?.undo
                ?.phase,
        )
        assertEquals(
            request,
            submitting.importReview
                ?.sessionManagement
                ?.undo
                ?.pending,
        )

        val receipt =
            ImportSessionUndoReceipt(
                requestId = request.requestId,
                voidedTransactionIds = listOf("tx-candidate-a"),
                createdAt = Instant.parse("2026-12-03T00:00:00Z"),
            )
        val created = ImportSessionUndoCommitLoad.Result(ImportSessionUndoResult.Created(receipt))
        assertSame(
            submitting,
            reducer.reduce(submitting, P503UiEvent.ImportSessionUndoCommitted("other-request", "session-a", 3L, created)),
            "an outcome for another request id must never land",
        )
        assertSame(
            submitting,
            reducer.reduce(submitting, P503UiEvent.ImportSessionUndoCommitted("undo-request-1", "session-a", 2L, created)),
            "an outcome captured in an earlier visit must not land after the scope epoch moved",
        )
        assertSame(
            submitting,
            reducer.reduce(submitting, P503UiEvent.ImportSessionUndoCommitted("undo-request-1", "session-b", 3L, created)),
        )

        val succeeded =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(submitting, P503UiEvent.ImportSessionUndoCommitted("undo-request-1", "session-a", 3L, created)),
            )
        assertEquals(
            ImportSessionUndoPhase.SUCCEEDED,
            succeeded.importReview
                ?.sessionManagement
                ?.undo
                ?.phase,
        )
        assertEquals(
            receipt,
            succeeded.importReview
                ?.sessionManagement
                ?.undo
                ?.receipt,
        )
    }

    @Test
    fun oneExplicitAuthorizationFreezesThePreviewedMembersAndIsSingleFlight() {
        val members = listOf(undoMember("candidate-a"), undoMember("candidate-b"))
        val readied = openedSession(undoView(phase = ImportSessionUndoPhase.READY, preview = availablePreview(members = members)))

        // Any added, dropped or edited member is a different (unauthorized) batch.
        assertSame(
            readied,
            reducer.reduce(
                readied,
                P503UiEvent.AuthorizeImportSessionUndo(undoRequest(members = listOf(undoMember("candidate-a")))),
            ),
        )

        val request = undoRequest(members = members)
        val submitting =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(readied, P503UiEvent.AuthorizeImportSessionUndo(request)),
            )
        assertEquals(
            request,
            submitting.importReview
                ?.sessionManagement
                ?.undo
                ?.pending,
        )
        assertEquals(
            members,
            submitting.importReview
                ?.sessionManagement
                ?.undo
                ?.pending
                ?.members,
        )

        // A second tap — even a fresh request id over the same members — is single-flight absorbed.
        val second = undoRequest(requestId = "undo-request-2", members = members)
        assertSame(submitting, reducer.reduce(submitting, P503UiEvent.AuthorizeImportSessionUndo(second)))
        assertEquals(
            request.requestId,
            submitting.importReview
                ?.sessionManagement
                ?.undo
                ?.pending
                ?.requestId,
            "one round produces exactly one request id",
        )

        // The host's pre-landing re-check accepts only the frozen request on the frozen round.
        val undo = assertNotNull(submitting.importReview?.sessionManagement?.undo)
        assertTrue(importSessionUndoCommitLandingAdmits(undo, request, "session-a", 3L))
        assertFalse(importSessionUndoCommitLandingAdmits(undo, second, "session-a", 3L))
        assertFalse(importSessionUndoCommitLandingAdmits(undo.copy(phase = ImportSessionUndoPhase.READY), request, "session-a", 3L))
        assertFalse(importSessionUndoCommitLandingAdmits(undo, request, "session-a", 4L))
    }

    @Test
    fun unknownRecheckReusesTheSameRequestAndANotRunRecheckKeepsIt() {
        val request = undoRequest()
        val readied = openedSession(undoView(phase = ImportSessionUndoPhase.READY, preview = availablePreview()))
        val submitting = reducer.reduce(readied, P503UiEvent.AuthorizeImportSessionUndo(request))

        val unknown =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(submitting, P503UiEvent.ImportSessionUndoCommitted("undo-request-1", "session-a", 3L, ImportSessionUndoCommitLoad.Unknown)),
            )
        assertEquals(
            ImportSessionUndoPhase.UNKNOWN,
            unknown.importReview
                ?.sessionManagement
                ?.undo
                ?.phase,
        )
        assertEquals(
            request,
            unknown.importReview
                ?.sessionManagement
                ?.undo
                ?.pending,
        )

        // No automatic retry: a fresh preview cannot replace the frozen round while the outcome is unknown.
        assertSame(unknown, reducer.reduce(unknown, P503UiEvent.RequestImportSessionUndoPreview("session-a")))

        val rechecking =
            assertIs<P503AppState.OverviewEmpty>(reducer.reduce(unknown, P503UiEvent.RecheckImportSessionUndo))
        assertEquals(
            ImportSessionUndoPhase.SUBMITTING,
            rechecking.importReview
                ?.sessionManagement
                ?.undo
                ?.phase,
        )
        assertTrue(assertNotNull(rechecking.importReview?.sessionManagement?.undo).rechecking)

        // The recheck never ran (no lease / use case not invoked): keep the SAME pending request and
        // stay UNKNOWN — never fall back to READY, which would mint a second authorization id.
        val stillUnknown =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    rechecking,
                    P503UiEvent.ImportSessionUndoCommitted("undo-request-1", "session-a", 3L, ImportSessionUndoCommitLoad.NotRun),
                ),
            )
        val stillUnknownUndo = assertNotNull(stillUnknown.importReview?.sessionManagement?.undo)
        assertEquals(ImportSessionUndoPhase.UNKNOWN, stillUnknownUndo.phase)
        assertEquals(request, stillUnknownUndo.pending)
        assertTrue(stillUnknownUndo.rechecking)
        assertSame(stillUnknown, reducer.reduce(stillUnknown, P503UiEvent.RequestImportSessionUndoPreview("session-a")))

        // A FIRST attempt that never ran did not authorize or write anything, so READY is honest.
        val notRunFirst =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    submitting,
                    P503UiEvent.ImportSessionUndoCommitted("undo-request-1", "session-a", 3L, ImportSessionUndoCommitLoad.NotRun),
                ),
            )
        val firstUndo = assertNotNull(notRunFirst.importReview?.sessionManagement?.undo)
        assertEquals(ImportSessionUndoPhase.READY, firstUndo.phase)
        assertNull(firstUndo.pending)
        assertFalse(firstUndo.rechecking)

        // An explicit recheck that reaches a determinate outcome succeeds with the same id.
        val recheckAgain = reducer.reduce(stillUnknown, P503UiEvent.RecheckImportSessionUndo)
        val receipt =
            ImportSessionUndoReceipt(
                requestId = request.requestId,
                voidedTransactionIds = listOf("tx-candidate-a"),
                createdAt = Instant.parse("2026-12-03T00:00:00Z"),
            )
        val succeeded =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    recheckAgain,
                    P503UiEvent.ImportSessionUndoCommitted(
                        "undo-request-1",
                        "session-a",
                        3L,
                        ImportSessionUndoCommitLoad.Result(ImportSessionUndoResult.NoChange(receipt)),
                    ),
                ),
            )
        val succeededUndo = assertNotNull(succeeded.importReview?.sessionManagement?.undo)
        assertEquals(ImportSessionUndoPhase.SUCCEEDED, succeededUndo.phase)
        assertEquals(receipt, succeededUndo.receipt)
        assertNull(succeededUndo.pending)
    }

    @Test
    fun aDeterminateSuccessKeepsTheScopedFilterAndIgnoresARepeatedLanding() {
        val request = undoRequest()
        val scoped =
            overview(
                ImportReviewView(
                    rows = listOf(row("candidate-a", "session-a")),
                    openSessionInputRef = "session-a",
                    sessionScopeEpoch = 3L,
                    sessionManagement =
                        ImportSessionManagementView(
                            openedDetailInputRef = "session-a",
                            detailRequestId = 1L,
                            undo =
                                undoView(
                                    phase = ImportSessionUndoPhase.SUBMITTING,
                                    preview = availablePreview(),
                                    pending = request,
                                ),
                        ),
                ),
            )
        val created =
            ImportSessionUndoCommitLoad.Result(
                ImportSessionUndoResult.Created(
                    ImportSessionUndoReceipt(
                        requestId = request.requestId,
                        voidedTransactionIds = listOf("tx-candidate-a"),
                        createdAt = Instant.parse("2026-12-03T00:00:00Z"),
                    ),
                ),
            )
        val landed =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(scoped, P503UiEvent.ImportSessionUndoCommitted("undo-request-1", "session-a", 3L, created)),
            )
        assertEquals("session-a", landed.importReview?.openSessionInputRef, "the scoped filter survives the undo")
        assertEquals(listOf("candidate-a"), landed.importReview?.rows?.map { it.candidateId.value })
        assertEquals(
            ImportSessionUndoPhase.SUCCEEDED,
            landed.importReview
                ?.sessionManagement
                ?.undo
                ?.phase,
        )

        // A duplicated landing (a replay hop) is absorbed: the receipt is presented exactly once.
        assertSame(
            landed,
            reducer.reduce(landed, P503UiEvent.ImportSessionUndoCommitted("undo-request-1", "session-a", 3L, created)),
        )
    }

    @Test
    fun everyBlockKindHasAVisibleReason() {
        ImportSessionUndoBlockKind.entries.forEach { kind ->
            val text =
                importSessionUndoBlockText(
                    ImportSessionUndoBlock(kind = kind, candidateId = "candidate-a", transactionId = "tx-candidate-a"),
                )
            assertTrue(text.isNotBlank(), "no visible reason for $kind")
            assertTrue(text.contains("候选 candidate-a"), "reason must name the candidate: $text")
            assertTrue(text.contains("账目 tx-candidate-a"), "reason must name the transaction: $text")
            if (kind == ImportSessionUndoBlockKind.MEMBER_KIND_NOT_RESTORABLE) {
                assertEquals(
                    "导入记录的账目类型不可恢复，撤销后无法从回收站恢复：候选 candidate-a 账目 tx-candidate-a",
                    text,
                )
            }
        }
    }

    /**
     * SR-02: the whole-session undo is offered only to a session that HAS a header. A header-less
     * aggregated pick really exists on this ledger but names no batch member set, so the panel
     * withholds the entry and says why; a detail still being read proves nothing either way.
     */
    @Test
    fun wholeSessionUndoIsOfferedOnlyForASessionWithAHeader() {
        val recorded =
            ImportSessionDetail.Recorded(
                recovery(items = listOf(item(0, confirmedTransactionId = "transaction-confirmed"))),
            )
        val aggregated =
            ImportSessionDetail.Aggregated(
                inputRef = "session-legacy",
                items = listOf(item(0, confirmedTransactionId = "transaction-confirmed")),
                unprovenRows = listOf(ImportSessionUnprovenRow(recordOrdinal = 1, sourceId = "source-1")),
            )

        assertTrue(importSessionUndoOffered(recorded), "a headed session can be voided as a batch")
        assertNull(importSessionUndoWithheldNotice(recorded), "a headed session needs no withholding notice")

        assertFalse(importSessionUndoOffered(aggregated), "a header-less session names no batch member set")
        val withheld = assertNotNull(importSessionUndoWithheldNotice(aggregated))
        assertTrue(withheld.contains("无会话表头"), withheld)
        assertTrue(withheld.contains("无法确定整批撤销的成员集合"), withheld)
        assertTrue(withheld.contains("仅作展示，不能整批撤销"), withheld)

        assertFalse(importSessionUndoOffered(null), "a detail still being read proves nothing yet")
        assertNull(importSessionUndoWithheldNotice(null), "the reading line is the only output while loading")
    }

    @Test
    fun anUndoIntentRunsOnlyOnTheGraphGenerationItWasClickedUnder() {
        assertTrue(importSessionUndoGenerationAdmits(4, 4))
        assertFalse(importSessionUndoGenerationAdmits(4, 5), "a reopened runtime is a different database")
        assertFalse(importSessionUndoGenerationAdmits(4, 3))
    }

    // ------------------------------ 亲友代付: the recorded detail's effective-state lines

    /**
     * A session whose batch was voided no longer lets the confirmation line read as
     * "N posted". The creation confirmation stays the base count and the voided subset is named on
     * the same line; a session with nothing voided keeps the original line byte for byte.
     */
    @Test
    fun aVoidedBatchNamesItsVoidedCountAndAnUntouchedSessionKeepsTheOriginalLine() {
        val untouched =
            recovery(
                items =
                    listOf(
                        item(0, confirmedTransactionId = "transaction-confirmed", confirmedEffective = true),
                        item(1),
                    ),
            )
        assertEquals(0, untouched.voidedConfirmedCount)
        val untouchedLines = importSessionDetailLines(ImportSessionDetail.Recorded(untouched))
        assertTrue(
            untouchedLines.contains("已入账 1 条（依据权威确认记录）"),
            untouchedLines.toString(),
        )
        assertFalse(untouchedLines.any { it.contains("已撤销") }, untouchedLines.toString())

        val voided =
            recovery(
                items =
                    listOf(
                        item(0, confirmedTransactionId = "transaction-confirmed", confirmedEffective = true),
                        item(1, confirmedTransactionId = "transaction-voided", confirmedEffective = false),
                    ),
            )
        assertEquals(1, voided.voidedConfirmedCount)
        val voidedLines = importSessionDetailLines(ImportSessionDetail.Recorded(voided))
        assertTrue(
            voidedLines.contains("已入账 2 条（依据权威确认记录；其中 1 条已撤销，可从回收站恢复）"),
            voidedLines.toString(),
        )
    }

    /**
     * 亲友代付重开提示: the notice counts the rows whose stored review marker names a third-party
     * payer and states, verbatim, why the confirmation gate refuses them and why a reopen is not
     * an eventual auto-posting. The marker count is the whole predicate: no selection or
     * confirmation is consulted.
     */
    @Test
    fun aProxyPaymentSessionNamesItsCountAndExplainsTheRefusalOnReopen() {
        val recovery =
            recovery(
                items =
                    listOf(
                        item(0, reviewMarker = "review:third-party-payment"),
                        item(1, reviewMarker = "review:third-party-payment"),
                        item(2, reviewMarker = "review:unknown-payment-method"),
                        item(3),
                    ),
            )
        assertEquals(2, importSessionProxyPaymentCount(recovery))
        val lines = importSessionDetailLines(ImportSessionDetail.Recorded(recovery))
        assertTrue(
            lines.contains(
                "亲友代付 2 条：资金承担人未证明为本人，确认门会拒绝；" +
                    "重开会话不会自动入账，须补资金承担证据后逐条决定。",
            ),
            lines.toString(),
        )
    }

    @Test
    fun aSessionWithoutProxyPaymentRowsShowsNoProxyPaymentNotice() {
        val recovery =
            recovery(
                items =
                    listOf(
                        item(0, reviewMarker = "review:unknown-payment-method"),
                        item(1, confirmedTransactionId = "transaction-confirmed", confirmedEffective = true),
                    ),
            )
        assertEquals(0, importSessionProxyPaymentCount(recovery))
        val lines = importSessionDetailLines(ImportSessionDetail.Recorded(recovery))
        assertFalse(lines.any { it.contains("亲友代付") }, lines.toString())
    }

    private companion object {
        private val scopeA = ImportReviewScope.Session("session-a")
    }
}
