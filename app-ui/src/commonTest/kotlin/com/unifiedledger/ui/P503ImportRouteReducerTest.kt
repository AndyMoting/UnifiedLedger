package com.unifiedledger.ui

import com.unifiedledger.application.ImportCandidateDetailResult
import com.unifiedledger.application.ImportCandidateDetailRow
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportCompleteness
import com.unifiedledger.application.ImportDuplicateReviewsResult
import com.unifiedledger.application.ImportDuplicateStatus
import com.unifiedledger.application.ImportFundingState
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.ImportRouteKind
import com.unifiedledger.application.ImportRouteProjection
import com.unifiedledger.application.ImportRouteRevisionResult
import com.unifiedledger.application.LedgerCurrentState
import com.unifiedledger.application.ParseManualExpenseAmount
import com.unifiedledger.application.SpineDiagnostics
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * D-372 batch 2c regression: the route append's post-write state machine. It pins the two states
 * that must never be conflated — Accepted-but-unconfirmed vs outcome-unknown — and the QC-2C-03
 * landing rule: a result for A while detail B is open merges A's row into the list with a list
 * notice, leaving B's form and progress untouched.
 */
class P503ImportRouteReducerTest {
    private val ledgerId = LedgerId("ledger-route-reducer")
    private val cny = CurrencyUnit("CNY", 2)
    private val reducer: P503Reducer = P503ReducerImpl(ParseManualExpenseAmount(), cny)
    private val emptyState = LedgerCurrentState(ledgerId, transactions = emptyList(), balances = emptyList())

    private fun row(
        id: String,
        routeSequence: Int? = null,
        candidateStatus: String = "incomplete",
        candidateKind: String = "transfer_flow_missing_leg",
        fundingState: ImportFundingState = ImportFundingState.SETTLED,
        sessionDefaultSelected: Boolean? = null,
        duplicateStatus: ImportDuplicateStatus? = null,
    ): ImportReviewRow =
        ImportReviewRow(
            candidateId = ImportCandidateId(id),
            candidateKind = candidateKind,
            sourceInputRef = "pick-route-1",
            amountMinor = 1_234L,
            currencyCode = "CNY",
            currencyPrecision = 2,
            occurredAt = "2026-03-15T02:00:00Z",
            directionToken = "out",
            statusToken = "settled",
            fundingState = fundingState,
            completeness = ImportCompleteness.VALID_INCOMPLETE,
            contentHash = "sha256:$id",
            candidateStatus = candidateStatus,
            requiresConfirmation = true,
            confidence = "high",
            duplicateStatus = duplicateStatus,
            paymentProfileVariant = null,
            paymentProfileAssetLegKindToken = null,
            paymentProfileCreditLegKindToken = null,
            sessionDefaultSelected = sessionDefaultSelected,
            route =
                routeSequence?.let { sequence ->
                    ImportRouteProjection(
                        sequence = sequence,
                        kind = ImportRouteKind.ORDINARY_EXPENSE,
                        categoryId = "category-food",
                        fundingAccountId = "asset-payment",
                        fromAccountId = null,
                        toAccountId = null,
                        reviewFlags = "review:missing-leg-as-ordinary",
                    )
                },
        )

    private fun found(row: ImportReviewRow): ImportCandidateDetailResult = ImportCandidateDetailResult.Found(ImportCandidateDetailRow(row = row, statusHistoryCount = 1L))

    private fun overview(vararg rows: ImportReviewRow): P503AppState.OverviewEmpty =
        P503AppState.OverviewEmpty(
            state = emptyState,
            selectedTab = P503Tab.HOME,
            importSurface = true,
            importReview = ImportReviewView(rows = rows.toList()),
        )

    private fun detail(
        id: String,
        row: ImportReviewRow,
        overview: P503AppState.OverviewEmpty = overview(row),
        form: ImportDecisionDraft = ImportDecisionDraft(categoryId = CategoryId("category-food"), fundingAccountId = AccountId("asset-payment")),
        routeSubmitting: Boolean = true,
    ): P503AppState.ImportCandidateDetail =
        P503AppState.ImportCandidateDetail(
            overview = overview,
            candidateId = ImportCandidateId(id),
            detail = found(row),
            duplicates = ImportDuplicateReviewsResult.NoDuplicates,
            form = form,
            routeSubmitting = routeSubmitting,
        )

    @Test
    fun aResultForAWhileBMergesARowIntoTheListAndKeepsBUntouched() {
        val rowA = row("candidate-a")
        val rowB = row("candidate-b", routeSequence = 1)
        val state = detail("candidate-b", rowB, overview(rowA, rowB))
        val refreshedA = row("candidate-a", routeSequence = 2)

        val next =
            reducer.reduce(
                state,
                P503UiEvent.ImportRouteResult(
                    candidateId = ImportCandidateId("candidate-a"),
                    result = ImportRouteRevisionResult.Accepted(2),
                    detail = found(refreshedA),
                    duplicates = ImportDuplicateReviewsResult.NoDuplicates,
                ),
            )
        val detailState = assertIs<P503AppState.ImportCandidateDetail>(next)
        assertEquals(ImportCandidateId("candidate-b"), detailState.candidateId)
        assertEquals(state.form, detailState.form)
        assertEquals(state.notice, detailState.notice)
        assertNull(detailState.overview.importReview?.notice)
        assertEquals(
            2,
            detailState.overview.importReview
                ?.rows
                ?.first { it.candidateId == ImportCandidateId("candidate-a") }
                ?.route
                ?.sequence,
        )
        assertEquals(
            1,
            detailState.overview.importReview
                ?.rows
                ?.first { it.candidateId == ImportCandidateId("candidate-b") }
                ?.route
                ?.sequence,
        )
    }

    @Test
    fun anAcceptedButUnconfirmedAppendBlocksRetryUntilAReloadFindsTheRoute() {
        val rowA = row("candidate-a")
        val state = detail("candidate-a", rowA)
        val afterResult =
            assertIs<P503AppState.ImportCandidateDetail>(
                reducer.reduce(
                    state,
                    P503UiEvent.ImportRouteResult(
                        candidateId = ImportCandidateId("candidate-a"),
                        result = ImportRouteRevisionResult.Accepted(1),
                        detail = ImportCandidateDetailResult.Unavailable,
                        readFailureCode = IMPORT_ROUTE_READ_AFTER_WRITE_FAILED,
                    ),
                ),
            )
        assertEquals(ImportRouteWriteState.APPENDED_UNCONFIRMED, afterResult.routeWriteState)
        assertEquals(1, afterResult.routeWriteSequence)
        assertFalse(importRouteAppendAllowed(afterResult, rowA))
        assertEquals(ImportReviewNotice.ReviewReadFailed, afterResult.notice)

        // A re-read with no route cannot clear an Accepted append: the route must appear.
        val stillUnconfirmed =
            assertIs<P503AppState.ImportCandidateDetail>(
                reducer.reduce(
                    afterResult,
                    P503UiEvent.ImportRouteDetailReloaded(ImportCandidateId("candidate-a"), found(rowA)),
                ),
            )
        assertEquals(ImportRouteWriteState.APPENDED_UNCONFIRMED, stillUnconfirmed.routeWriteState)
        assertEquals(ImportReviewNotice.ReviewReadFailed, stillUnconfirmed.notice)

        val confirmed =
            assertIs<P503AppState.ImportCandidateDetail>(
                reducer.reduce(
                    stillUnconfirmed,
                    P503UiEvent.ImportRouteDetailReloaded(
                        ImportCandidateId("candidate-a"),
                        found(row("candidate-a", routeSequence = 1)),
                    ),
                ),
            )
        assertEquals(ImportRouteWriteState.NONE, confirmed.routeWriteState)
        assertNull(confirmed.routeWriteSequence)
        assertNull(confirmed.notice)
        assertEquals(
            1,
            confirmed.detail
                .let { (it as ImportCandidateDetailResult.Found).detail.row.route?.sequence },
        )
    }

    @Test
    fun anUnknownOutcomeIsClearedByAnAuthoritativeNoRouteRead() {
        val rowA = row("candidate-a")
        val state = detail("candidate-a", rowA)
        val afterUnknown =
            assertIs<P503AppState.ImportCandidateDetail>(
                reducer.reduce(
                    state,
                    P503UiEvent.ImportRouteResult(
                        candidateId = ImportCandidateId("candidate-a"),
                        detail = found(rowA),
                        writeOutcomeUnknownCode = IMPORT_ROUTE_WRITE_OUTCOME_UNKNOWN,
                    ),
                ),
            )
        // The targeted read proved no route exists: the append did not land and retry is allowed.
        assertEquals(ImportRouteWriteState.NONE, afterUnknown.routeWriteState)
        assertTrue(importRouteAppendAllowed(afterUnknown, rowA))
        assertIs<ImportReviewNotice.ReviewSubmitFailed>(afterUnknown.notice)
    }

    @Test
    fun aRejectedAppendIsDefinitelyNotLandedAndAllowsCorrection() {
        val rowA = row("candidate-a")
        val state = detail("candidate-a", rowA)
        val afterRejected =
            assertIs<P503AppState.ImportCandidateDetail>(
                reducer.reduce(
                    state,
                    P503UiEvent.ImportRouteResult(
                        candidateId = ImportCandidateId("candidate-a"),
                        result = ImportRouteRevisionResult.Rejected(SpineDiagnostics.routeNotAuthorized(ImportCandidateId("candidate-a"))),
                    ),
                ),
            )
        assertEquals(ImportRouteWriteState.NONE, afterRejected.routeWriteState)
        assertTrue(importRouteAppendAllowed(afterRejected, rowA))
        assertIs<ImportReviewNotice.ReviewRejected>(afterRejected.notice)
    }

    @Test
    fun aStaleRejectionWithAFreshlyLandedRouteStillMergesTheList() {
        val rowA = row("candidate-a")
        val state = detail("candidate-a", rowA, overview(rowA))
        val next =
            assertIs<P503AppState.ImportCandidateDetail>(
                reducer.reduce(
                    state,
                    P503UiEvent.ImportRouteResult(
                        candidateId = ImportCandidateId("candidate-a"),
                        result = ImportRouteRevisionResult.Rejected(SpineDiagnostics.routeSequenceStale(ImportCandidateId("candidate-a"))),
                        detail = found(row("candidate-a", routeSequence = 1)),
                    ),
                ),
            )
        // The detail now shows the landed route AND the carried list was refreshed with it.
        assertEquals(
            1,
            next.overview.importReview
                ?.rows
                ?.single()
                ?.route
                ?.sequence,
        )
        assertEquals(ImportRouteWriteState.NONE, next.routeWriteState)
        assertIs<ImportReviewNotice.ReviewRejected>(next.notice)
    }

    @Test
    fun aReloadStartedOnTheOpenDetailLandsItsSuccessfulRead() {
        val rowA = row("candidate-a")
        val started =
            assertIs<P503AppState.ImportCandidateDetail>(
                reducer.reduce(
                    detail("candidate-a", rowA).copy(
                        routeWriteState = ImportRouteWriteState.APPENDED_UNCONFIRMED,
                        routeWriteSequence = 1,
                    ),
                    P503UiEvent.ReloadImportRouteDetail,
                ),
            )
        assertTrue(started.routeReloadPending)
        val landed =
            assertIs<P503AppState.ImportCandidateDetail>(
                reducer.reduce(
                    started,
                    P503UiEvent.ImportRouteDetailReloaded(
                        ImportCandidateId("candidate-a"),
                        found(row("candidate-a", routeSequence = 1)),
                    ),
                ),
            )
        assertFalse(landed.routeReloadPending)
        assertEquals(ImportRouteWriteState.NONE, landed.routeWriteState)
        assertNull(landed.notice)
    }

    @Test
    fun lateReloadEventsOnTheOverviewAreAbsorbedInsteadOfThrowing() {
        val state = overview(row("candidate-a"))
        // The central route-family guard absorbs both late reload events on the overview; without
        // it the reduce dispatch would reach `unhandled`/ISE.
        assertSame(
            state,
            reducer.reduce(state, P503UiEvent.ReloadImportRouteDetail),
        )
        assertSame(
            state,
            reducer.reduce(
                state,
                P503UiEvent.ImportRouteDetailReloaded(
                    ImportCandidateId("candidate-a"),
                    found(row("candidate-a", routeSequence = 1)),
                ),
            ),
        )
    }

    @Test
    fun aSuccessfulRepairSelectsTheRowUnlessTheUserCancelledIt() {
        val untouched = detail("candidate-a", row("candidate-a"), overview(row("candidate-a")))
        val selected =
            assertIs<P503AppState.ImportCandidateDetail>(
                reducer.reduce(
                    untouched,
                    P503UiEvent.ImportRouteResult(
                        candidateId = ImportCandidateId("candidate-a"),
                        result = ImportRouteRevisionResult.Accepted(1),
                        detail = found(row("candidate-a", routeSequence = 1)),
                    ),
                ),
            )
        assertTrue(ImportCandidateId("candidate-a") in selected.overview.importReview!!.selectedCandidateIds)

        val cancelledOverview =
            overview(row("candidate-a")).copy(
                importReview =
                    overview(row("candidate-a")).importReview!!.copy(
                        userTouchedCandidateIds = setOf(ImportCandidateId("candidate-a")),
                        selectedCandidateIds = emptySet(),
                    ),
            )
        val cancelled = detail("candidate-a", row("candidate-a"), cancelledOverview)
        val afterCancel =
            assertIs<P503AppState.ImportCandidateDetail>(
                reducer.reduce(
                    cancelled,
                    P503UiEvent.ImportRouteResult(
                        candidateId = ImportCandidateId("candidate-a"),
                        result = ImportRouteRevisionResult.Accepted(1),
                        detail = found(row("candidate-a", routeSequence = 1)),
                    ),
                ),
            )
        assertFalse(ImportCandidateId("candidate-a") in afterCancel.overview.importReview!!.selectedCandidateIds)
    }

    @Test
    fun aLateReloadForAnotherCandidateCannotClearBsPendingOrLand() {
        val rowB = row("candidate-b", routeSequence = 1)
        val state =
            detail("candidate-b", rowB).copy(
                routeReloadPending = true,
                routeWriteState = ImportRouteWriteState.OUTCOME_UNKNOWN,
            )
        val next = reducer.reduce(state, P503UiEvent.ImportRouteDetailReloaded(ImportCandidateId("candidate-a"), found(row("candidate-a"))))
        assertEquals(state, next)
    }

    @Test
    fun theOverviewAppliesAnAcceptedButUnreadRouteAsAReadFailureOnTheList() {
        val rowA = row("candidate-a")
        val next =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    overview(rowA),
                    P503UiEvent.ImportRouteResult(
                        candidateId = ImportCandidateId("candidate-a"),
                        result = ImportRouteRevisionResult.Accepted(1),
                        detail = ImportCandidateDetailResult.Unavailable,
                        readFailureCode = IMPORT_ROUTE_READ_AFTER_WRITE_FAILED,
                    ),
                ),
            )
        assertEquals(ImportReviewNotice.ReviewReadFailed, next.importReview?.notice)
        assertEquals(1, next.importReview?.rows?.size)
    }

    @Test
    fun seededForbiddenRoutesAndNoFundsRowsNeverPreselectOrSelect() {
        // Seeded credit route: classification is non-selectable and no default selection.
        val creditRoute =
            row("candidate-credit", routeSequence = 1, candidateStatus = "pending_confirmation", candidateKind = "credit_expense")
        assertFalse(classifyImportCandidate(creditRoute).selectable)
        assertFalse(importReviewRowSelectedByDefault(creditRoute))
        // Seeded mixed route, incomplete shape.
        val mixedRoute =
            row("candidate-mixed", routeSequence = 1, candidateKind = "mixed_payment")
        assertFalse(classifyImportCandidate(mixedRoute).selectable)
        assertFalse(importReviewRowSelectedByDefault(mixedRoute))
        // NO_FUNDS with a persisted selected fact stays unselected.
        val noFunds =
            row(
                "candidate-nofunds",
                candidateStatus = "pending_confirmation",
                candidateKind = "ordinary_flow",
                fundingState = ImportFundingState.NO_FUNDS,
                sessionDefaultSelected = true,
            )
        assertFalse(importReviewRowSelectedByDefault(noFunds))

        // A stored route suppresses the candidate-kind draft form; an unrouted pending ordinary
        // row still shows it.
        assertFalse(
            importRouteDetailShowsDraftForm(
                row("candidate-routed", routeSequence = 1, candidateStatus = "pending_confirmation", candidateKind = "ordinary_flow"),
            ),
        )
        assertTrue(
            importRouteDetailShowsDraftForm(
                row("candidate-unrouted", candidateStatus = "pending_confirmation", candidateKind = "ordinary_flow"),
            ),
        )
    }
}
