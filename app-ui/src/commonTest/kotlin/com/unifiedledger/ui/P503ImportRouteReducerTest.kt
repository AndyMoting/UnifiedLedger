package com.unifiedledger.ui

import com.unifiedledger.application.ImportCandidateDetailResult
import com.unifiedledger.application.ImportCandidateDetailRow
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportCompleteness
import com.unifiedledger.application.ImportDuplicateReviewsResult
import com.unifiedledger.application.ImportDuplicateStatus
import com.unifiedledger.application.ImportFormatCapabilities
import com.unifiedledger.application.ImportFundingState
import com.unifiedledger.application.ImportRefundBlockedReason
import com.unifiedledger.application.ImportRefundRouting
import com.unifiedledger.application.ImportRefundUnlinkedReason
import com.unifiedledger.application.ImportRequestId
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
        directionToken: String = "out",
        statusToken: String = "settled",
        fundingRuleId: String? = null,
        route: ImportRouteProjection? = null,
    ): ImportReviewRow =
        ImportReviewRow(
            candidateId = ImportCandidateId(id),
            candidateKind = candidateKind,
            sourceInputRef = "pick-route-1",
            amountMinor = 1_234L,
            currencyCode = "CNY",
            currencyPrecision = 2,
            occurredAt = "2026-03-15T02:00:00Z",
            directionToken = directionToken,
            statusToken = statusToken,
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
            fundingRuleId = fundingRuleId,
            route =
                route ?: routeSequence?.let { sequence ->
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

    private fun found(
        row: ImportReviewRow,
        routing: ImportRefundRouting? = null,
    ): ImportCandidateDetailResult = ImportCandidateDetailResult.Found(ImportCandidateDetailRow(row = row, statusHistoryCount = 1L, refundRouting = routing))

    /** A parser-proven generic refund income row (batch 3 C1's only refund-source shape). */
    private fun refundRow(
        id: String,
        route: ImportRouteProjection? = null,
        candidateStatus: String = "incomplete",
    ): ImportReviewRow =
        row(
            id,
            candidateStatus = candidateStatus,
            candidateKind = "ordinary_flow",
            directionToken = "in",
            statusToken = "refund_settled",
            fundingRuleId = "alipay-asset-refund-income-v1",
            route = route,
        ).copy(sessionFormatId = ImportFormatCapabilities.ALIPAY_CSV.identifier.value)

    private fun linkedRefundProjection(
        originalTransactionId: String? = "tx-orig-1",
        inheritedCategoryId: String? = "category-food",
        fundingAccountId: String? = "asset-receipt",
    ) = ImportRouteProjection(
        sequence = 1,
        kind = ImportRouteKind.REFUND_RECEIPT,
        categoryId = null,
        fundingAccountId = fundingAccountId,
        fromAccountId = null,
        toAccountId = null,
        reviewFlags = null,
        originalTransactionId = originalTransactionId,
        inheritedCategoryId = inheritedCategoryId,
    )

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
        routing: ImportRefundRouting? = null,
    ): P503AppState.ImportCandidateDetail =
        P503AppState.ImportCandidateDetail(
            overview = overview,
            candidateId = ImportCandidateId(id),
            detail = found(row, routing),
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
        val detail = assertIs<ImportCandidateDetailResult.Found>(confirmed.detail)
        val route = detail.detail.row.route
        assertEquals(1, route?.sequence)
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

    // ---- D-372 batch 3 C1: the refund detail's linkage, no-degrade and re-review ----

    @Test
    fun aLinkedRefundOffersOnlyTheRefundReceiptRouteAndABlockedVerdictOffersNone() {
        val linkedRow = refundRow("c-linked")
        val linkedVerdict = ImportRefundRouting.Linked("tx-orig-1", "category-food")
        val linked = detail("c-linked", linkedRow, routeSubmitting = false, routing = linkedVerdict)
        // The offer names the refund receipt; blocked/unread offer nothing, while an unlinked
        // verdict with zero OR multiple trusted originals is the explicit fallback.
        assertEquals(ImportRouteKind.REFUND_RECEIPT, importRouteRepairKind(linkedRow, linkedVerdict))
        assertNull(importRouteRepairKind(linkedRow, ImportRefundRouting.Blocked(ImportRefundBlockedReason.CAPACITY_EXCEEDED)))
        assertNull(importRouteRepairKind(linkedRow, null))
        assertEquals(
            ImportRouteKind.REFUND_FALLBACK_INCOME,
            importRouteRepairKind(linkedRow, ImportRefundRouting.Unlinked(ImportRefundUnlinkedReason.MULTIPLE_TRUSTED_ORIGINALS)),
        )
        val offer = assertIs<ImportRefundRouteOffer.Linked>(importRefundRouteOffer(linkedRow, linkedVerdict))
        assertEquals("tx-orig-1", offer.originalTransactionId)
        assertEquals("category-food", offer.inheritedCategoryId)
        // The ordinary candidate-kind form is never shown beside a refund source: the only
        // confirmable entry is the refund route (a plain ordinary confirm is refused by the gate).
        assertFalse(importRouteDetailShowsDraftForm(linkedRow))

        val submitting =
            assertIs<P503AppState.ImportCandidateDetail>(
                reducer.reduce(linked, P503UiEvent.SubmitImportRoute(ImportRouteKind.REFUND_RECEIPT)),
            )
        assertTrue(submitting.routeSubmitting)
        // The reducer refuses a kind the verdict did not authorize (no "saving" state at all).
        listOf(ImportRouteKind.ORDINARY_INCOME, ImportRouteKind.REFUND_FALLBACK_INCOME).forEach { kind ->
            assertFalse(
                assertIs<P503AppState.ImportCandidateDetail>(
                    reducer.reduce(linked, P503UiEvent.SubmitImportRoute(kind)),
                ).routeSubmitting,
            )
        }

        // A blocked verdict — and an unread one — offer no confirmable action at all.
        val blocked = detail("c-blocked", refundRow("c-blocked"), routeSubmitting = false, routing = ImportRefundRouting.Blocked(ImportRefundBlockedReason.CAPACITY_EXCEEDED))
        val blockedRow = refundRow("c-blocked")
        assertFalse(importRouteAppendAllowed(blocked, blockedRow))
        assertFalse(importRouteEntryAvailable(blockedRow, ImportRefundRouting.Blocked(ImportRefundBlockedReason.CAPACITY_EXCEEDED)))
        assertFalse(importRouteEntryAvailable(blockedRow, null))
        assertTrue(importRefundOfferText(ImportRefundRouteOffer.Blocked(ImportRefundBlockedReason.CAPACITY_EXCEEDED))!!.contains("暂不提供入账动作"))
        assertTrue(importRefundOfferText(ImportRefundRouteOffer.RoutingUnread)!!.contains("尚未读取"))
        assertFalse(
            assertIs<P503AppState.ImportCandidateDetail>(
                reducer.reduce(blocked, P503UiEvent.SubmitImportRoute(ImportRouteKind.REFUND_FALLBACK_INCOME)),
            ).routeSubmitting,
        )
    }

    @Test
    fun anUnlinkedRefundOffersOnlyTheExplicitFallbackRoute() {
        val unlinkedRow = refundRow("c-unlinked")
        val verdict = ImportRefundRouting.Unlinked(ImportRefundUnlinkedReason.NO_TRUSTED_ORIGINAL)
        val unlinked = detail("c-unlinked", unlinkedRow, routeSubmitting = false, routing = verdict)
        assertEquals(ImportRouteKind.REFUND_FALLBACK_INCOME, importRouteRepairKind(unlinkedRow, verdict))
        assertTrue(importRouteAppendAllowed(unlinked, unlinkedRow))
        val offer = assertIs<ImportRefundRouteOffer.Fallback>(importRefundRouteOffer(unlinkedRow, verdict))
        assertEquals(ImportRefundUnlinkedReason.NO_TRUSTED_ORIGINAL, offer.reason)
        assertTrue(importRefundOfferText(offer)!!.contains("退款返款"))
        assertTrue(importRefundOfferText(offer)!!.contains("没有指向任何可信原支出"))
        // The fallback stores the unlinked review marker; a linked route never does.
        assertEquals(
            com.unifiedledger.application.IMPORT_ROUTE_REVIEW_FLAG_REFUND_FALLBACK_UNLINKED,
            importRouteRepairReviewFlags(unlinkedRow, verdict),
        )
        assertNull(
            importRouteRepairReviewFlags(
                unlinkedRow,
                ImportRefundRouting.Linked("tx-orig-1", "category-food"),
            ),
        )
        assertTrue(
            assertIs<P503AppState.ImportCandidateDetail>(
                reducer.reduce(unlinked, P503UiEvent.SubmitImportRoute(ImportRouteKind.REFUND_FALLBACK_INCOME)),
            ).routeSubmitting,
        )
        // The linked kind is refused on an unlinked verdict.
        assertFalse(
            assertIs<P503AppState.ImportCandidateDetail>(
                reducer.reduce(unlinked, P503UiEvent.SubmitImportRoute(ImportRouteKind.REFUND_RECEIPT)),
            ).routeSubmitting,
        )
    }

    @Test
    fun aStoredRefundRouteWhoseLinkIsGoneIsNotDowngradedAndAllowsAReReview() {
        val storedRoute = linkedRefundProjection()
        val storedRow = refundRow("c-stored", route = storedRoute)
        val blockedVerdict = ImportRefundRouting.Blocked(ImportRefundBlockedReason.CAPACITY_EXCEEDED)
        val stale = detail("c-stored", storedRow, routeSubmitting = false, routing = blockedVerdict)

        assertTrue(
            importRefundStoredRouteNeedsReview(
                storedRow,
                importRefundRouteOffer(storedRow, blockedVerdict),
            ),
        )
        assertTrue(
            importRefundStoredRouteNeedsReview(
                storedRow,
                importRefundRouteOffer(
                    storedRow,
                    ImportRefundRouting.Unlinked(ImportRefundUnlinkedReason.NO_TRUSTED_ORIGINAL),
                ),
            ),
        )
        // A still-proven link with the same derived facts needs no review.
        assertFalse(
            importRefundStoredRouteNeedsReview(
                storedRow,
                importRefundRouteOffer(
                    storedRow,
                    ImportRefundRouting.Linked("tx-orig-1", "category-food"),
                ),
            ),
        )
        // The stale revision is never silently replaced: no second append, and no fallback switch.
        assertFalse(importRouteAppendAllowed(stale, storedRow))
        assertNull(importRouteRepairKind(storedRow, blockedVerdict))
        // With the derived category gone the route is not confirmable, so it is not selectable;
        // a route whose read can still derive both facts stays the authorization (the store
        // re-checks capacity/currency at confirm and refuses without a downgrade).
        assertFalse(importRouteProjectionDataGateAllows(storedRow.copy(route = linkedRefundProjection(inheritedCategoryId = null))))
        assertTrue(importRouteProjectionDataGateAllows(storedRow))
        assertEquals(
            ImportRouteKind.REFUND_RECEIPT,
            storedRow.route?.kind,
        )

        // The re-review is a targeted read: it lands the SAME revision and clears the flag
        // without appending anything or rewriting the stored route.
        val started =
            assertIs<P503AppState.ImportCandidateDetail>(
                reducer.reduce(stale, P503UiEvent.ReloadImportRouteDetail),
            )
        assertTrue(started.routeReloadPending)
        val landed =
            assertIs<P503AppState.ImportCandidateDetail>(
                reducer.reduce(
                    started,
                    P503UiEvent.ImportRouteDetailReloaded(
                        ImportCandidateId("c-stored"),
                        found(storedRow, blockedVerdict),
                    ),
                ),
            )
        assertFalse(landed.routeReloadPending)
        assertEquals(ImportRouteWriteState.NONE, landed.routeWriteState)
        val landedDetail = assertIs<ImportCandidateDetailResult.Found>(landed.detail)
        val route = landedDetail.detail.row.route
        assertEquals(1, route?.sequence)
        assertEquals("tx-orig-1", route?.originalTransactionId)
    }

    @Test
    fun theReviewMarkerCopyCoversTheGenericBatch3Reasons() {
        // Both generic reasons the parser writes on a kept row render as business explanations,
        // never as a raw token (the lead-requested copy for the unrecognized settled type).
        assertTrue(
            importSessionReviewMarkerText("review:unrecognized-settled-type")!!
                .contains("未识别的已结算类型，按实际方向计入普通收支，请复核"),
        )
        assertTrue(importSessionReviewMarkerText("review:missing-leg-as-ordinary")!!.contains("由缺腿转账修正为普通收支"))
    }

    // ---- D-372 route re-decision: the explicit re-save of a stale refund revision ----

    @Test
    fun aStoredFallbackRevisionCanBeExplicitlyReSavedAsALinkedRefund() {
        val storedFallback =
            ImportRouteProjection(
                sequence = 1,
                kind = ImportRouteKind.REFUND_FALLBACK_INCOME,
                categoryId = "category-income-refund",
                fundingAccountId = "asset-receipt",
                fromAccountId = null,
                toAccountId = null,
                reviewFlags = com.unifiedledger.application.IMPORT_ROUTE_REVIEW_FLAG_REFUND_FALLBACK_UNLINKED,
            )
        val storedRow = refundRow("c-fallback-stale", route = storedFallback)
        // The original became provable: the ONLY new decision is an explicit linked refund.
        val linkedVerdict = ImportRefundRouting.Linked("tx-orig-9", "category-food")
        assertEquals(ImportRouteKind.REFUND_RECEIPT, importRefundRouteResaveKind(storedRow, linkedVerdict))
        assertEquals(ImportRouteKind.REFUND_RECEIPT, importRouteAuthorizedKind(storedRow, linkedVerdict))
        assertTrue(importRouteResaveAvailable(storedRow, linkedVerdict))
        // It is a re-save, not a first-revision entry; the CAS uses what this detail observed.
        assertFalse(importRouteEntryAvailable(storedRow, linkedVerdict))
        assertEquals(1, importRouteExpectedSequence(storedRow))
        assertEquals(0, importRouteExpectedSequence(refundRow("c-refund-no-route")))

        val state = detail("c-fallback-stale", storedRow, routeSubmitting = false, routing = linkedVerdict)
        assertTrue(importRouteAppendAllowed(state, storedRow))
        assertTrue(
            assertIs<P503AppState.ImportCandidateDetail>(
                reducer.reduce(state, P503UiEvent.SubmitImportRoute(ImportRouteKind.REFUND_RECEIPT)),
            ).routeSubmitting,
        )
        // The superseded fallback shape is no longer authorized by this verdict.
        assertFalse(
            assertIs<P503AppState.ImportCandidateDetail>(
                reducer.reduce(state, P503UiEvent.SubmitImportRoute(ImportRouteKind.REFUND_FALLBACK_INCOME)),
            ).routeSubmitting,
        )

        // The same-shape safe case offers nothing: a stored link the verdict still matches.
        val matchingRow = refundRow("c-linked-same", route = linkedRefundProjection())
        val sameVerdict = ImportRefundRouting.Linked("tx-orig-1", "category-food")
        assertNull(importRefundRouteResaveKind(matchingRow, sameVerdict))
        assertNull(importRouteAuthorizedKind(matchingRow, sameVerdict))
        assertFalse(importRouteResaveAvailable(matchingRow, sameVerdict))
        assertFalse(importRouteAppendAllowed(detail("c-linked-same", matchingRow, routeSubmitting = false, routing = sameVerdict), matchingRow))
        // A stored non-refund route keeps the single-revision rule untouched.
        assertNull(importRouteAuthorizedKind(row("c-ordinary-routed", routeSequence = 1), null))
    }

    @Test
    fun aStoredLinkedRevisionWithADifferentProvenOriginalOnlyAcceptsANewLink() {
        val storedRow = refundRow("c-linked-differs", route = linkedRefundProjection())
        val otherVerdict = ImportRefundRouting.Linked("tx-orig-2", "category-food")
        assertEquals(ImportRouteKind.REFUND_RECEIPT, importRefundRouteResaveKind(storedRow, otherVerdict))
        assertTrue(importRouteResaveAvailable(storedRow, otherVerdict))
        val changedCategory = ImportRefundRouting.Linked("tx-orig-1", "category-other")
        assertEquals(ImportRouteKind.REFUND_RECEIPT, importRefundRouteResaveKind(storedRow, changedCategory))
        // The stored linked revision of an explicit Unlinked verdict may only become the fallback.
        assertEquals(
            ImportRouteKind.REFUND_FALLBACK_INCOME,
            importRefundRouteResaveKind(
                storedRow,
                ImportRefundRouting.Unlinked(ImportRefundUnlinkedReason.NO_TRUSTED_ORIGINAL),
            ),
        )
    }

    @Test
    fun aBlockedOrUnreadVerdictNeverOffersAReSave() {
        val storedRow = refundRow("c-linked-blocked", route = linkedRefundProjection())
        val blocked = ImportRefundRouting.Blocked(ImportRefundBlockedReason.CAPACITY_EXCEEDED)
        assertNull(importRefundRouteResaveKind(storedRow, blocked))
        assertNull(importRouteAuthorizedKind(storedRow, blocked))
        assertFalse(importRouteResaveAvailable(storedRow, blocked))
        assertNull(importRouteAuthorizedKind(storedRow, null))
        assertFalse(importRouteResaveAvailable(storedRow, null))

        val state = detail("c-linked-blocked", storedRow, routeSubmitting = false, routing = blocked)
        assertFalse(importRouteAppendAllowed(state, storedRow))
        // Both refund kinds are absorbed as a zero change (no "saving" marker, no new revision).
        listOf(ImportRouteKind.REFUND_FALLBACK_INCOME, ImportRouteKind.REFUND_RECEIPT).forEach { kind ->
            assertEquals(state, reducer.reduce(state, P503UiEvent.SubmitImportRoute(kind)))
        }
        // The stored revision itself is untouched, so the confirmation still sees the same facts.
        assertEquals(1, storedRow.route?.sequence)
        assertEquals("tx-orig-1", storedRow.route?.originalTransactionId)
        assertEquals("category-food", storedRow.route?.inheritedCategoryId)
        // A confirmed duplicate still blocks the re-save path (the never-relaxed gate).
        assertFalse(
            importRouteResaveAvailable(
                storedRow.copy(duplicateStatus = ImportDuplicateStatus.CONFIRMED_DUPLICATE),
                ImportRefundRouting.Linked("tx-orig-2", "category-food"),
            ),
        )
        assertFalse(
            importRouteResaveAvailable(
                storedRow.copy(usedForReconciliation = true),
                ImportRefundRouting.Linked("tx-orig-2", "category-food"),
            ),
        )
    }

    // ---- D-372 / PRODUCT_REQUIREMENTS L103: per-item exclusion on the authorization page ----

    @Test
    fun theAuthorizationPageExcludesOneItemUntilTheSnapshotIsFrozen() {
        val rows = listOf(row("candidate-a"), row("candidate-b"))
        val baseOverview = overview(*rows.toTypedArray())
        val page =
            P503AppState.ImportBatchConfirm(
                overview =
                    baseOverview.copy(
                        importReview =
                            baseOverview.importReview!!.copy(
                                selectedCandidateIds = setOf(ImportCandidateId("candidate-a"), ImportCandidateId("candidate-b")),
                            ),
                    ),
            )
        val excluded =
            assertIs<P503AppState.ImportBatchConfirm>(
                reducer.reduce(page, P503UiEvent.ToggleImportCandidateSelection(ImportCandidateId("candidate-a"))),
            )
        assertEquals(
            setOf(ImportCandidateId("candidate-b")),
            excluded.overview.importReview!!.selectedCandidateIds,
        )
        // The exclusion is pinned as an explicit user decision, so reseeding cannot resurrect it.
        assertTrue(ImportCandidateId("candidate-a") in excluded.overview.importReview!!.userTouchedCandidateIds)
        // The page (and therefore the authorization ids) now presents only the remaining item.
        assertEquals(
            listOf(ImportCandidateId("candidate-b")),
            importBatchConfirmItems(excluded.overview.importReview).map { it.candidateId },
        )
        assertEquals(
            listOf(ImportCandidateId("candidate-b")),
            importBatchSnapshotCandidateIds(excluded.overview.importReview!!),
        )
        // Exclusion is remove-only: the same action cannot re-add the item from this page.
        val again =
            assertIs<P503AppState.ImportBatchConfirm>(
                reducer.reduce(excluded, P503UiEvent.ToggleImportCandidateSelection(ImportCandidateId("candidate-a"))),
            )
        assertEquals(
            setOf(ImportCandidateId("candidate-b")),
            again.overview.importReview!!.selectedCandidateIds,
        )

        // An already authorized batch is frozen: the same event leaves the snapshot untouched.
        val submitting =
            P503AppState.ImportBatchSubmitting(
                overview = excluded.overview,
                confirmedAt = "2026-09-14T08:00:00Z",
                items =
                    listOf(
                        ImportBatchSubmittingItem(
                            ImportBatchItem(ImportCandidateId("candidate-b"), ImportRequestId("request-b")),
                        ),
                    ),
            )
        assertSame(
            submitting,
            reducer.reduce(submitting, P503UiEvent.ToggleImportCandidateSelection(ImportCandidateId("candidate-b"))),
        )
    }
}
