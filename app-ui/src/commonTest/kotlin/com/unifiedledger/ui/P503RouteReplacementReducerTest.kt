package com.unifiedledger.ui

import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRouteReplacementPreview
import com.unifiedledger.application.ImportRouteReplacementPreviewDirection
import com.unifiedledger.application.ImportRouteReplacementPreviewLeg
import com.unifiedledger.application.ImportRouteReplacementPreviewLegRole
import com.unifiedledger.application.ImportRouteReplacementPreviewOffer
import com.unifiedledger.application.ImportRouteReplacementReceipt
import com.unifiedledger.application.ImportRouteReplacementResult
import com.unifiedledger.application.LedgerCurrentState
import com.unifiedledger.application.ManualRefundCandidate
import com.unifiedledger.application.ParseManualExpenseAmount
import com.unifiedledger.application.PaymentAccountOption
import com.unifiedledger.application.RouteReplacementDiagnostics
import com.unifiedledger.application.SpineDiagnostics
import com.unifiedledger.application.TransactionDetail
import com.unifiedledger.application.TransactionDetailResult
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionVersionId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * D-372 batch 4 state-machine vectors (recovery §14-15).
 *
 * Pins: the preview landing's transaction-id guard, the HOME-only open gate, the per-surface TOKEN
 * guard of every asynchronous outcome (a late page/refresh/result/read-back of replacement A can
 * never mutate replacement B), the frozen request id (minted once, absorbed on a duplicate confirm,
 * never swapped), the submit-in-flight vs UNKNOWN distinction (only the latter is re-checkable), the
 * dedupe of a repeated determinate result, the determinate/stale/conflict/graph-change result
 * mapping, the success read-back as ONE transition into a fresh detail, the read-back failure that
 * keeps request+receipt and disables a second commit, the bounded candidate-page accumulation and the
 * family's absorption in every other state.
 */
class P503RouteReplacementReducerTest {
    private val ledgerId = LedgerId("ledger-local-test")
    private val cny = CurrencyUnit("CNY", 2)
    private val reducer: P503Reducer = P503ReducerImpl(ParseManualExpenseAmount(), cny)
    private val emptyState = LedgerCurrentState(ledgerId, transactions = emptyList(), balances = emptyList())
    private val transactionId = TransactionId("tx-route-1")
    private val versionId = TransactionVersionId("version-route-1")
    private val candidateId = ImportCandidateId("candidate-route-1")
    private val observedAccount = AccountId("asset-observed")
    private val otherAccount = AccountId("asset-other")
    private val requestId = ImportRequestId("request-route-1")
    private val statisticsAt = Instant.parse("2026-03-15T02:00:00Z")
    private val token = 7L
    private val generation = 3

    // ---- fixtures ----

    private fun overview(): P503AppState.OverviewEmpty = P503AppState.OverviewEmpty(emptyState)

    private fun preview(
        offer: ImportRouteReplacementPreviewOffer =
            ImportRouteReplacementPreviewOffer.CompleteOwnTransfer(fixedFromAccountId = observedAccount, fixedToAccountId = null),
        direction: ImportRouteReplacementPreviewDirection = ImportRouteReplacementPreviewDirection.OUT,
        assetMinor: Long = -10000L,
    ): ImportRouteReplacementPreview =
        ImportRouteReplacementPreview(
            candidateId = candidateId,
            transactionId = transactionId,
            candidateKind = "ordinary_flow",
            providerFormat = "wechat-xlsx",
            sourceId = "source-1",
            sourceRouteKind = null,
            currentVersionId = versionId,
            expectedContentHash = "content-hash-1",
            authorizedRouteSequence = 1,
            latestRouteSequence = 1,
            direction = direction,
            legs =
                listOf(
                    ImportRouteReplacementPreviewLeg(
                        accountId = observedAccount,
                        amountMinor = assetMinor,
                        currencyCode = "CNY",
                        currencyPrecision = 2,
                        role = ImportRouteReplacementPreviewLegRole.OWNED_REAL_ASSET,
                    ),
                    ImportRouteReplacementPreviewLeg(
                        accountId = AccountId("category-expense"),
                        amountMinor = -assetMinor,
                        currencyCode = "CNY",
                        currencyPrecision = 2,
                        role = ImportRouteReplacementPreviewLegRole.COUNTERPART,
                    ),
                ),
            offer = offer,
        )

    private fun successDetail(id: TransactionId = transactionId): TransactionDetailResult.Success =
        TransactionDetailResult.Success(
            TransactionDetail(
                ledgerId = ledgerId,
                transactionId = id,
                currentVersionId = versionId,
                kind = com.unifiedledger.domain.TransactionKind.EXPENSE,
                occurredAt = statisticsAt,
                statisticsAt = statisticsAt,
                note = null,
                legs = emptyList(),
                creationEntry = com.unifiedledger.application.CreationEntry.IMPORT_CREATED,
                reconciliation = com.unifiedledger.application.TransactionReconciliationProjection(emptyList(), null),
            ),
        )

    private fun detailState(
        preview: ImportRouteReplacementPreview? = preview(),
        result: TransactionDetailResult = successDetail(),
    ): P503AppState.TransactionDetail =
        P503AppState.TransactionDetail(
            overview = overview(),
            originTab = P503Tab.HOME,
            transactionId = transactionId,
            detail = result,
            routeReplacementPreview = preview,
            routeReplacementGraphGeneration = generation,
        )

    private fun surface(
        preview: ImportRouteReplacementPreview? = preview(),
        target: RouteReplacementTargetDraft = RouteReplacementTargetDraft.Transfer(destinationAccountId = otherAccount),
        submitting: Boolean = false,
        submitUnknown: Boolean = false,
        receipt: ImportRouteReplacementReceipt? = null,
        stale: Boolean = false,
        readbackFailed: Boolean = false,
        surfaceToken: Long = token,
        targetOptions: RouteReplacementTargetOptions =
            RouteReplacementTargetOptions.Loaded(
                listOf(
                    PaymentAccountOption(observedAccount, cny, "观察账户"),
                    PaymentAccountOption(otherAccount, cny, "储蓄卡"),
                ),
            ),
    ): P503AppState.RouteReplacement =
        P503AppState.RouteReplacement(
            overview = overview(),
            transactionId = transactionId,
            surfaceToken = surfaceToken,
            graphGeneration = generation,
            preview = preview,
            targetOptions = targetOptions,
            target = target,
            submitting = submitting,
            submitUnknown = submitUnknown,
            receipt = receipt,
            stale = stale,
            readbackFailed = readbackFailed,
        )

    /** A linked-refund surface: the observed leg is a POSITIVE arrival, so capacities filter. */
    private fun refundSurface(
        target: RouteReplacementTargetDraft = RouteReplacementTargetDraft.None,
        rows: List<ManualRefundCandidate> = emptyList(),
        pageOffset: Int = 0,
        hasMore: Boolean = false,
    ): P503AppState.RouteReplacement =
        P503AppState.RouteReplacement(
            overview = overview(),
            transactionId = transactionId,
            surfaceToken = token,
            graphGeneration = generation,
            preview =
                preview(
                    offer = ImportRouteReplacementPreviewOffer.LinkedRefund(destinationAccountId = observedAccount),
                    direction = ImportRouteReplacementPreviewDirection.IN,
                    assetMinor = 20000L,
                ),
            targetOptions = RouteReplacementTargetOptions.Unavailable,
            target = target,
            refundCandidates = RouteReplacementRefundCandidatePage(rows = rows, pageOffset = pageOffset, hasMore = hasMore),
        )

    private fun receipt(): ImportRouteReplacementReceipt =
        ImportRouteReplacementReceipt(
            requestId = requestId,
            candidateId = candidateId,
            transactionId = transactionId,
            versionId = TransactionVersionId("version-replacement"),
            routeSequence = 2,
            routeKindStorage = com.unifiedledger.application.IMPORT_ROUTE_REPLACEMENT_TRANSFER_ROUTE_KIND,
        )

    private fun candidate(
        id: String,
        remainingMinor: Long = 20000L,
    ): ManualRefundCandidate =
        ManualRefundCandidate(
            transactionId = TransactionId(id),
            occurredAt = statisticsAt,
            categoryId = CategoryId("category-food"),
            categoryName = "餐饮",
            structuralCap = Money.ofMinor(20000L, cny),
            remaining = Money.ofMinor(remainingMinor, cny),
        )

    // ---- the preview landing ----

    @Test
    fun thePreviewLandingAppliesOnlyToTheMatchingSuccessfulDetailAndCarriesItsGeneration() {
        val state = detailState()
        val landed =
            reducer.reduce(
                state,
                P503UiEvent.RouteReplacementPreviewLanded(
                    transactionId = transactionId,
                    preview = preview(),
                    targetOptions = RouteReplacementTargetOptions.Unavailable,
                    graphGeneration = generation,
                ),
            )
        val detail = assertIs<P503AppState.TransactionDetail>(landed)
        assertEquals(preview(), detail.routeReplacementPreview)
        assertEquals(generation, detail.routeReplacementGraphGeneration)

        // A landing for another transaction is absorbed whole (no cross-detail attachment).
        assertSame(
            state,
            reducer.reduce(
                state,
                P503UiEvent.RouteReplacementPreviewLanded(transactionId = TransactionId("tx-other"), preview = preview()),
            ),
        )
        // A non-Success detail never accepts a preview.
        val notFound = detailState(result = TransactionDetailResult.NotFound)
        assertSame(
            notFound,
            reducer.reduce(notFound, P503UiEvent.RouteReplacementPreviewLanded(transactionId = transactionId, preview = preview())),
        )
        // Any other state absorbs it.
        val overview = overview()
        assertSame(
            overview,
            reducer.reduce(overview, P503UiEvent.RouteReplacementPreviewLanded(transactionId = transactionId, preview = preview())),
        )
    }

    @Test
    fun aHomeDetailWithAnAvailablePreviewOpensTheSurfaceCarryingTheTokenAndGeneration() {
        val available = preview()
        val opened = reducer.reduce(detailState(preview = available), P503UiEvent.OpenRouteReplacement(token, generation))
        val surface = assertIs<P503AppState.RouteReplacement>(opened)
        assertEquals(transactionId, surface.transactionId)
        assertEquals(token, surface.surfaceToken)
        assertEquals(generation, surface.graphGeneration)
        assertSame(available, surface.preview)
        assertEquals(RouteReplacementTargetDraft.None, surface.target)
        // The transfer picker starts LOADING: the HOME detail preview landing never read the catalog.
        assertEquals(RouteReplacementTargetOptions.NotLoaded, surface.targetOptions)
        // The linked-refund shape has no account picker at all.
        val refund =
            reducer.reduce(
                detailState(
                    preview =
                        preview(
                            offer = ImportRouteReplacementPreviewOffer.LinkedRefund(destinationAccountId = observedAccount),
                            direction = ImportRouteReplacementPreviewDirection.IN,
                            assetMinor = 10000L,
                        ),
                ),
                P503UiEvent.OpenRouteReplacement(token, generation),
            )
        assertEquals(
            RouteReplacementTargetOptions.Unavailable,
            assertIs<P503AppState.RouteReplacement>(refund).targetOptions,
        )

        // No preview → the open is absorbed (no dead surface).
        val noPreview = detailState(preview = null)
        assertSame(noPreview, reducer.reduce(noPreview, P503UiEvent.OpenRouteReplacement(token, generation)))
        // A stray dispatch elsewhere is still absorbed.
        val overview = overview()
        assertSame(overview, reducer.reduce(overview, P503UiEvent.OpenRouteReplacement(token, generation)))
    }

    @Test
    fun theOnOpenTargetOptionsLandingAppliesOnlyToItsOwnSurfaceInstance() {
        val opened =
            assertIs<P503AppState.RouteReplacement>(
                reducer.reduce(detailState(), P503UiEvent.OpenRouteReplacement(token, generation)),
            )
        val landed =
            assertIs<P503AppState.RouteReplacement>(
                reducer.reduce(
                    opened,
                    P503UiEvent.RouteReplacementTargetOptionsLanded(
                        transactionId = transactionId,
                        surfaceToken = token,
                        options = RouteReplacementTargetOptions.Loaded(emptyList()),
                    ),
                ),
            )
        assertEquals(RouteReplacementTargetOptions.Loaded(emptyList()), landed.targetOptions)
        // A late options landing from ANOTHER instance never mutates this one.
        assertSame(
            landed,
            reducer.reduce(
                landed,
                P503UiEvent.RouteReplacementTargetOptionsLanded(
                    transactionId = transactionId,
                    surfaceToken = token + 1,
                    options = RouteReplacementTargetOptions.Unavailable,
                ),
            ),
        )
        // A typed failure is its own landing (loading ends, picker says so).
        val failed =
            assertIs<P503AppState.RouteReplacement>(
                reducer.reduce(
                    opened,
                    P503UiEvent.RouteReplacementTargetOptionsLanded(transactionId, token, RouteReplacementTargetOptions.Unavailable),
                ),
            )
        assertEquals(RouteReplacementTargetOptions.Unavailable, failed.targetOptions)
    }

    // ---- exits ----

    @Test
    fun closeAndBackReturnThePreservedOverviewButNeverWhileACommitIsInFlight() {
        val state = surface()
        assertSame(state.overview, reducer.reduce(state, P503UiEvent.CloseRouteReplacement))
        assertSame(state.overview, reducer.reduce(state, P503UiEvent.Back))
        val submitting = reducer.reduce(state, P503UiEvent.ConfirmRouteReplacement(requestId))
        assertTrue(assertIs<P503AppState.RouteReplacement>(submitting).submitting)
        assertSame(submitting, reducer.reduce(submitting, P503UiEvent.CloseRouteReplacement))
        assertSame(submitting, reducer.reduce(submitting, P503UiEvent.Back))
    }

    // ---- target selection ----

    @Test
    fun aTargetChoiceWritesTheMissingSideOnlyAndClearsAPreSubmitNotice() {
        val failed =
            reducer.reduce(
                surface(target = RouteReplacementTargetDraft.None),
                P503UiEvent.ConfirmRouteReplacement(requestId),
            )
        assertFalse(assertIs<P503AppState.RouteReplacement>(failed).submitting)
        val selected = reducer.reduce(failed, P503UiEvent.SelectRouteReplacementDestinationAccount(otherAccount))
        assertEquals(
            RouteReplacementTargetDraft.Transfer(destinationAccountId = otherAccount),
            assertIs<P503AppState.RouteReplacement>(selected).target,
        )
    }

    @Test
    fun targetSelectionAcceptsOnlyAMemberOfTheCurrentEligibleSet() {
        val state = surface(target = RouteReplacementTargetDraft.None)
        // A member of the loaded, observed-excluded projection is accepted.
        val selected =
            assertIs<P503AppState.RouteReplacement>(
                reducer.reduce(state, P503UiEvent.SelectRouteReplacementDestinationAccount(otherAccount)),
            )
        assertEquals(RouteReplacementTargetDraft.Transfer(destinationAccountId = otherAccount), selected.target)
        // The OBSERVED account is not eligible, and neither is an arbitrary/unloaded id.
        assertSame(state, reducer.reduce(state, P503UiEvent.SelectRouteReplacementDestinationAccount(observedAccount)))
        assertSame(state, reducer.reduce(state, P503UiEvent.SelectRouteReplacementDestinationAccount(AccountId("account-not-loaded"))))
        // While the options are still loading there is nothing to choose from.
        val loading = surface(target = RouteReplacementTargetDraft.None, targetOptions = RouteReplacementTargetOptions.NotLoaded)
        assertSame(loading, reducer.reduce(loading, P503UiEvent.SelectRouteReplacementDestinationAccount(otherAccount)))
        // A failed projection offers nothing either.
        val failedRead = surface(target = RouteReplacementTargetDraft.None, targetOptions = RouteReplacementTargetOptions.Unavailable)
        assertSame(failedRead, reducer.reduce(failedRead, P503UiEvent.SelectRouteReplacementDestinationAccount(otherAccount)))
    }

    @Test
    fun refundSelectionAcceptsOnlyALoadedCapacityMatchingCandidate() {
        val rows = listOf(candidate("tx-a"), candidate("tx-b", remainingMinor = 10000L))
        val state = refundSurface(rows = rows)
        val selected =
            assertIs<P503AppState.RouteReplacement>(
                reducer.reduce(state, P503UiEvent.SelectRouteReplacementOriginal(TransactionId("tx-a"))),
            )
        assertEquals(RouteReplacementTargetDraft.LinkedRefund(originalTransactionId = TransactionId("tx-a")), selected.target)
        // A row that fails the capacity filter (remaining < arrival) is a non-member.
        assertSame(state, reducer.reduce(state, P503UiEvent.SelectRouteReplacementOriginal(TransactionId("tx-b"))))
        // An arbitrary/unloaded original is a non-member.
        assertSame(state, reducer.reduce(state, P503UiEvent.SelectRouteReplacementOriginal(TransactionId("tx-not-loaded"))))
        // No rows loaded yet → nothing to choose from.
        val empty = refundSurface()
        assertSame(empty, reducer.reduce(empty, P503UiEvent.SelectRouteReplacementOriginal(TransactionId("tx-a"))))
    }

    @Test
    fun aLandingThatRemovesTheChosenTargetFromTheEligibleSetClearsTheChoice() {
        val chosen = surface()
        val third = PaymentAccountOption(AccountId("account-third"), cny, "第三个账户")
        val landed =
            assertIs<P503AppState.RouteReplacement>(
                reducer.reduce(
                    chosen,
                    P503UiEvent.RouteReplacementTargetOptionsLanded(
                        transactionId = transactionId,
                        surfaceToken = token,
                        options = RouteReplacementTargetOptions.Loaded(listOf(third)),
                        readEpoch = 4L,
                    ),
                ),
            )
        assertEquals(RouteReplacementTargetDraft.None, landed.target)
        assertFalse(routeReplacementCanConfirm(landed))
    }

    @Test
    fun anOlderReadEpochNeverOverwritesANewerOptionsOrCandidateLanding() {
        val state = surface(target = RouteReplacementTargetDraft.None)
        val newer =
            assertIs<P503AppState.RouteReplacement>(
                reducer.reduce(
                    state,
                    P503UiEvent.RouteReplacementTargetOptionsLanded(
                        transactionId,
                        token,
                        RouteReplacementTargetOptions.Loaded(listOf(PaymentAccountOption(otherAccount, cny, "储蓄卡"))),
                        readEpoch = 2L,
                    ),
                ),
            )
        // A LATE answer from an older read (epoch 1) is dropped whole.
        assertSame(
            newer,
            reducer.reduce(
                newer,
                P503UiEvent.RouteReplacementTargetOptionsLanded(transactionId, token, RouteReplacementTargetOptions.Unavailable, readEpoch = 1L),
            ),
        )
        // A newer epoch still applies.
        assertEquals(
            RouteReplacementTargetOptions.Unavailable,
            assertIs<P503AppState.RouteReplacement>(
                reducer.reduce(
                    newer,
                    P503UiEvent.RouteReplacementTargetOptionsLanded(transactionId, token, RouteReplacementTargetOptions.Unavailable, readEpoch = 3L),
                ),
            ).targetOptions,
        )
        // The same ordering holds for candidate pages: an older page never appends/replaces.
        val page =
            assertIs<P503AppState.RouteReplacement>(
                reducer.reduce(
                    surface(),
                    P503UiEvent.RouteReplacementRefundCandidatesLanded(
                        transactionId,
                        token,
                        listOf(candidate("tx-a")),
                        pageOffset = 50,
                        hasMore = true,
                        readEpoch = 2L,
                    ),
                ),
            )
        assertSame(
            page,
            reducer.reduce(
                page,
                P503UiEvent.RouteReplacementRefundCandidatesLanded(
                    transactionId,
                    token,
                    listOf(candidate("tx-old")),
                    pageOffset = 100,
                    hasMore = false,
                    readEpoch = 1L,
                ),
            ),
        )
    }

    @Test
    fun theRefreshLandingIsAReadBarrierForOlderReadsAndNeverTouchesASubmittedSurface() {
        val state = surface()
        // The refresh landing becomes the surface's read barrier (epoch 5).
        val refreshed =
            assertIs<P503AppState.RouteReplacement>(
                reducer.reduce(
                    state,
                    P503UiEvent.RouteReplacementPreviewRefreshed(transactionId, token, preview(), readEpoch = 5L),
                ),
            )
        // A candidate page minted BEFORE the barrier (epoch 4) must not append to the refreshed surface.
        assertSame(
            refreshed,
            reducer.reduce(
                refreshed,
                P503UiEvent.RouteReplacementRefundCandidatesLanded(
                    transactionId,
                    token,
                    listOf(candidate("tx-stale")),
                    pageOffset = 50,
                    hasMore = true,
                    readEpoch = 4L,
                ),
            ),
        )
        // An options landing minted before the barrier is dropped as well.
        assertSame(
            refreshed,
            reducer.reduce(
                refreshed,
                P503UiEvent.RouteReplacementTargetOptionsLanded(transactionId, token, RouteReplacementTargetOptions.Unavailable, readEpoch = 4L),
            ),
        )
        // A read minted AFTER the barrier applies normally.
        val appended =
            assertIs<P503AppState.RouteReplacement>(
                reducer.reduce(
                    refreshed,
                    P503UiEvent.RouteReplacementRefundCandidatesLanded(
                        transactionId,
                        token,
                        listOf(candidate("tx-fresh")),
                        pageOffset = 50,
                        hasMore = false,
                        readEpoch = 6L,
                    ),
                ),
            )
        assertEquals(listOf(candidate("tx-fresh")), appended.refundCandidates.rows)
        // A refresh landing after the confirm started is absorbed (whatever its barrier).
        val submitting = reducer.reduce(state, P503UiEvent.ConfirmRouteReplacement(requestId))
        assertSame(
            submitting,
            reducer.reduce(
                submitting,
                P503UiEvent.RouteReplacementPreviewRefreshed(transactionId, token, preview(), readEpoch = 9L),
            ),
        )
    }

    // ---- the frozen request ----

    @Test
    fun theConfirmStoresTheHostMintedRequestVerbatimAndAbsorbsADuplicate() {
        val state = surface()
        val confirmed = assertIs<P503AppState.RouteReplacement>(reducer.reduce(state, P503UiEvent.ConfirmRouteReplacement(requestId)))
        assertEquals(requestId, confirmed.requestId)
        assertTrue(confirmed.submitting)
        assertFalse(confirmed.submitUnknown)
        // A duplicate confirm with a DIFFERENT id is absorbed: the frozen request never moves.
        val duplicate =
            assertIs<P503AppState.RouteReplacement>(
                reducer.reduce(confirmed, P503UiEvent.ConfirmRouteReplacement(ImportRequestId("request-route-2"))),
            )
        assertEquals(requestId, duplicate.requestId)
        assertSame(confirmed, duplicate)
    }

    @Test
    fun aConfirmWithoutACompleteTargetOrOnAFinishedSurfaceIsAbsorbed() {
        val noTarget = surface(target = RouteReplacementTargetDraft.None)
        assertSame(noTarget, reducer.reduce(noTarget, P503UiEvent.ConfirmRouteReplacement(requestId)))
        val landed =
            assertIs<P503AppState.RouteReplacement>(
                reducer.reduce(
                    surface(),
                    P503UiEvent.RouteReplacementResult(transactionId, token, ImportRouteReplacementResult.Replaced(receipt())),
                ),
            )
        assertSame(landed, reducer.reduce(landed, P503UiEvent.ConfirmRouteReplacement(ImportRequestId("request-route-9"))))
        val stale =
            assertIs<P503AppState.RouteReplacement>(
                reducer.reduce(
                    surface(),
                    P503UiEvent.RouteReplacementResult(
                        transactionId,
                        token,
                        ImportRouteReplacementResult.Rejected(RouteReplacementDiagnostics.currentVersionStale(candidateId)),
                    ),
                ),
            )
        assertSame(stale, reducer.reduce(stale, P503UiEvent.ConfirmRouteReplacement(ImportRequestId("request-route-9"))))
    }

    // ---- results and the unknown distinction ----

    @Test
    fun aDeterminateSuccessRecordsTheFirstReceiptAndAbsorbsARepeatedOne() {
        val landed =
            assertIs<P503AppState.RouteReplacement>(
                reducer.reduce(
                    surface(submitting = true),
                    P503UiEvent.RouteReplacementResult(transactionId, token, ImportRouteReplacementResult.Replaced(receipt())),
                ),
            )
        assertEquals(receipt(), landed.receipt)
        assertFalse(landed.submitting)
        assertFalse(landed.submitUnknown)
        assertNull(landed.notice)
        assertFalse(routeReplacementCanConfirm(landed))

        // A duplicate/late determinate landing on the SAME surface is a pure no-op: the FIRST receipt
        // (and thus the host's single refresh/read-back arming) stays authoritative.
        assertSame(
            landed,
            reducer.reduce(
                landed,
                P503UiEvent.RouteReplacementResult(transactionId, token, ImportRouteReplacementResult.Replaced(receipt())),
            ),
        )
        val replayed =
            assertIs<P503AppState.RouteReplacement>(
                reducer.reduce(
                    surface(submitting = true),
                    P503UiEvent.RouteReplacementResult(
                        transactionId,
                        token,
                        ImportRouteReplacementResult.NoChange(receipt(), com.unifiedledger.application.IMPORT_ROUTE_REPLACEMENT_NO_CHANGE_REASON_CODE),
                    ),
                ),
            )
        assertEquals(receipt(), replayed.receipt)
    }

    @Test
    fun aLostCommitMarksTheSubmitUnknownAndOnlyThenEnablesTheManualRecheck() {
        val pending =
            assertIs<P503AppState.RouteReplacement>(
                reducer.reduce(surface(), P503UiEvent.ConfirmRouteReplacement(requestId)),
            )
        // While the submit is merely PENDING a re-check marker is refused (not checkable yet).
        assertSame(
            pending,
            reducer.reduce(pending, P503UiEvent.RetryRouteReplacementStatusCheck(transactionId, token, RouteReplacementCheckOutcome.ABSENT)),
        )
        val unknown =
            assertIs<P503AppState.RouteReplacement>(
                reducer.reduce(pending, P503UiEvent.RouteReplacementCommitUnresolved(transactionId, token)),
            )
        assertTrue(unknown.submitUnknown)
        assertTrue(unknown.submitting)
        assertEquals(requestId, unknown.requestId)
        val absent =
            assertIs<P503AppState.RouteReplacement>(
                reducer.reduce(unknown, P503UiEvent.RetryRouteReplacementStatusCheck(transactionId, token, RouteReplacementCheckOutcome.ABSENT)),
            )
        assertEquals(RouteReplacementCheckOutcome.ABSENT, absent.checkOutcome)
        // The re-check REQUEST itself mutates nothing.
        assertSame(absent, reducer.reduce(absent, P503UiEvent.RetryRouteReplacementStatusCheck(transactionId, token)))
        // Same request id throughout: never swapped, never re-minted.
        assertEquals(requestId, absent.requestId)
    }

    @Test
    fun aProvenNoWriteRefusalExitsSubmittingWithoutClaimingUnknown() {
        val pending =
            assertIs<P503AppState.RouteReplacement>(
                reducer.reduce(surface(), P503UiEvent.ConfirmRouteReplacement(requestId)),
            )
        val notSent =
            assertIs<P503AppState.RouteReplacement>(
                reducer.reduce(pending, P503UiEvent.RouteReplacementCommitNotSent(transactionId, token)),
            )
        // Proven no-write: NOT Unknown — the marker clears, the request is released, and a new
        // explicit confirmation is permitted.
        assertFalse(notSent.submitting)
        assertFalse(notSent.submitUnknown)
        assertNull(notSent.requestId)
        assertNull(notSent.receipt)
        assertEquals(RouteReplacementNotice.NotSent, notSent.notice)
        assertTrue(routeReplacementCanConfirm(notSent))
        // A no-write outcome after a receipt is refused (the receipt is authoritative).
        val landed =
            assertIs<P503AppState.RouteReplacement>(
                reducer.reduce(
                    surface(submitting = true),
                    P503UiEvent.RouteReplacementResult(transactionId, token, ImportRouteReplacementResult.Replaced(receipt())),
                ),
            )
        assertSame(landed, reducer.reduce(landed, P503UiEvent.RouteReplacementCommitNotSent(transactionId, token)))
    }

    @Test
    fun anUnknownOutcomeIsNeverClearedByAProvenNoWriteOrLostGenerationConclusion() {
        val unknown =
            assertIs<P503AppState.RouteReplacement>(
                reducer.reduce(
                    assertIs<P503AppState.RouteReplacement>(reducer.reduce(surface(), P503UiEvent.ConfirmRouteReplacement(requestId))),
                    P503UiEvent.RouteReplacementCommitUnresolved(transactionId, token),
                ),
            )
        assertTrue(unknown.submitUnknown)
        // The write may have landed: no pre-write/lost-graph conclusion may clear the Unknown marker.
        assertSame(unknown, reducer.reduce(unknown, P503UiEvent.RouteReplacementLostGeneration(transactionId, token)))
        assertSame(unknown, reducer.reduce(unknown, P503UiEvent.RouteReplacementCommitNotSent(transactionId, token)))
        // Only the status re-check may move it (and it stays Unknown while unproven).
        val stillUnknown =
            assertIs<P503AppState.RouteReplacement>(
                reducer.reduce(unknown, P503UiEvent.RetryRouteReplacementStatusCheck(transactionId, token, RouteReplacementCheckOutcome.UNAVAILABLE)),
            )
        assertTrue(stillUnknown.submitUnknown)
        assertEquals(requestId, stillUnknown.requestId)
        assertEquals(RouteReplacementCheckOutcome.UNAVAILABLE, stillUnknown.checkOutcome)
    }

    @Test
    fun aLostGenerationMarksThePreviewStaleAndDiscardsTheFrozenRequestWithoutPretendingAResult() {
        val pending =
            assertIs<P503AppState.RouteReplacement>(
                reducer.reduce(surface(), P503UiEvent.ConfirmRouteReplacement(requestId)),
            )
        val lost =
            assertIs<P503AppState.RouteReplacement>(
                reducer.reduce(pending, P503UiEvent.RouteReplacementLostGeneration(transactionId, token)),
            )
        assertFalse(lost.submitting)
        assertFalse(lost.submitUnknown)
        assertTrue(lost.stale)
        assertNull(lost.requestId)
        assertNull(lost.receipt)
        assertEquals(RouteReplacementNotice.GraphChanged, lost.notice)
    }

    @Test
    fun aStaleRejectionMarksThePreviewStaleAndDropsTheFrozenRequest() {
        val stale =
            assertIs<P503AppState.RouteReplacement>(
                reducer.reduce(
                    surface(submitting = true),
                    P503UiEvent.RouteReplacementResult(
                        transactionId,
                        token,
                        ImportRouteReplacementResult.Rejected(RouteReplacementDiagnostics.routeStale(candidateId)),
                    ),
                ),
            )
        assertTrue(stale.stale)
        assertNull(stale.requestId)
        assertEquals(RouteReplacementNotice.Stale("SPINE_ROUTE_REPLACEMENT_ROUTE_STALE"), stale.notice)
    }

    @Test
    fun aTypedRejectionSurfacesItsSafeCodeAndAConflictSurfacesTheIdentity() {
        val rejected =
            assertIs<P503AppState.RouteReplacement>(
                reducer.reduce(
                    surface(submitting = true),
                    P503UiEvent.RouteReplacementResult(
                        transactionId,
                        token,
                        ImportRouteReplacementResult.Rejected(RouteReplacementDiagnostics.targetInvalid(candidateId), "CAPACITY_Exceeded"),
                    ),
                ),
            )
        assertEquals(RouteReplacementNotice.Rejected("SPINE_ROUTE_REPLACEMENT_TARGET_INVALID", "CAPACITY_Exceeded"), rejected.notice)
        assertNull(rejected.requestId)
        assertFalse(rejected.submitting)

        val conflict =
            assertIs<P503AppState.RouteReplacement>(
                reducer.reduce(
                    surface(submitting = true),
                    P503UiEvent.RouteReplacementResult(
                        transactionId,
                        token,
                        ImportRouteReplacementResult.Rejected(SpineDiagnostics.requestIdentityConflict(requestId)),
                    ),
                ),
            )
        assertEquals(RouteReplacementNotice.RequestIdentityConflict(requestId), conflict.notice)
        assertFalse(routeReplacementCanConfirm(conflict))
    }

    // ---- the success read-back ----

    @Test
    fun theSuccessReadBackLandsAsOneFreshDetailTransition() {
        val surface = surface(surfaceToken = token)
        val readback = successDetail()
        val landed =
            reducer.reduce(
                surface,
                P503UiEvent.RouteReplacementReadbackLanded(
                    transactionId = transactionId,
                    surfaceToken = token,
                    detail = readback,
                    annotationHistory = emptyList(),
                    versionHistory = null,
                    preview = null,
                    targetOptions = RouteReplacementTargetOptions.Unavailable,
                    graphGeneration = generation,
                ),
            )
        val detail = assertIs<P503AppState.TransactionDetail>(landed)
        assertSame(surface.overview, detail.overview)
        assertEquals(P503Tab.HOME, detail.originTab)
        assertEquals(transactionId, detail.transactionId)
        assertSame(readback, detail.detail)
        assertEquals(emptyList(), detail.annotationHistory)
        assertNull(detail.returnTo)
        assertNull(detail.routeReplacementPreview)
        // The verified read-back's generation becomes the fresh detail's captured preview generation.
        assertEquals(generation, detail.routeReplacementGraphGeneration)
    }

    @Test
    fun theSuccessReadBackFailureKeepsTheRequestAndTheReceiptAndDisablesASecondCommit() {
        val pending =
            assertIs<P503AppState.RouteReplacement>(
                reducer.reduce(surface(), P503UiEvent.ConfirmRouteReplacement(requestId)),
            )
        val landed =
            assertIs<P503AppState.RouteReplacement>(
                reducer.reduce(
                    pending,
                    P503UiEvent.RouteReplacementResult(transactionId, token, ImportRouteReplacementResult.Replaced(receipt())),
                ),
            )
        val failed =
            assertIs<P503AppState.RouteReplacement>(
                reducer.reduce(landed, P503UiEvent.RouteReplacementReadbackFailed(transactionId, token)),
            )
        assertTrue(failed.readbackFailed)
        assertEquals(receipt(), failed.receipt)
        assertEquals(requestId, failed.requestId)
        assertEquals(RouteReplacementNotice.ReadbackFailed, failed.notice)
        assertFalse(routeReplacementCanConfirm(failed))
        // A commit-status re-check is NOT offered here: the receipt is authoritative, so the honest
        // recovery is the explicit read-back retry and the unknown resolver marker stays untouched.
        assertSame(
            failed,
            reducer.reduce(failed, P503UiEvent.RetryRouteReplacementStatusCheck(transactionId, token, RouteReplacementCheckOutcome.ABSENT)),
        )
    }

    // ---- the explicit preview re-read ----

    @Test
    fun thePreviewReReadDiscardsTheOldRequestAndTargetAndRequiresANewConfirmation() {
        val submitting =
            assertIs<P503AppState.RouteReplacement>(
                reducer.reduce(surface(), P503UiEvent.ConfirmRouteReplacement(requestId)),
            )
        // While a commit is in flight the re-read is absorbed (the request is still live).
        assertSame(
            submitting,
            reducer.reduce(
                submitting,
                P503UiEvent.RouteReplacementPreviewRefreshed(transactionId, token, preview()),
            ),
        )

        val stale =
            assertIs<P503AppState.RouteReplacement>(
                reducer.reduce(
                    surface(submitting = true),
                    P503UiEvent.RouteReplacementResult(
                        transactionId,
                        token,
                        ImportRouteReplacementResult.Rejected(RouteReplacementDiagnostics.currentVersionStale(candidateId)),
                    ),
                ),
            )
        val refreshed =
            assertIs<P503AppState.RouteReplacement>(
                reducer.reduce(stale, P503UiEvent.RouteReplacementPreviewRefreshed(transactionId, token, preview())),
            )
        assertNull(refreshed.requestId)
        assertNull(refreshed.receipt)
        assertFalse(refreshed.stale)
        assertEquals(RouteReplacementTargetDraft.None, refreshed.target)
        assertNull(refreshed.notice)
        assertFalse(routeReplacementCanConfirm(refreshed))
    }

    @Test
    fun aPreviewReReadThatNoLongerProvesAnOfferSaysSoAndKeepsConfirmDisabled() {
        val refreshed =
            assertIs<P503AppState.RouteReplacement>(
                reducer.reduce(surface(), P503UiEvent.RouteReplacementPreviewRefreshed(transactionId, token, preview = null)),
            )
        assertNull(refreshed.preview)
        assertEquals(RouteReplacementNotice.PreviewUnavailable, refreshed.notice)
        assertFalse(routeReplacementCanConfirm(refreshed))
    }

    // ---- the bounded candidate page ----

    @Test
    fun theCandidatePagesAppendByRawOffsetAndAFailureKeepsTheLoadedRows() {
        val state = surface()
        val loaded =
            assertIs<P503AppState.RouteReplacement>(
                reducer.reduce(
                    state,
                    P503UiEvent.RouteReplacementRefundCandidatesLanded(transactionId, token, listOf(candidate("tx-a")), pageOffset = 50, hasMore = true),
                ),
            )
        assertEquals(listOf(TransactionId("tx-a")), loaded.refundCandidates.rows.map { it.transactionId })
        assertEquals(50, loaded.refundCandidates.pageOffset)
        assertTrue(loaded.refundCandidates.hasMore)

        val appended =
            assertIs<P503AppState.RouteReplacement>(
                reducer.reduce(
                    loaded,
                    P503UiEvent.RouteReplacementRefundCandidatesLanded(transactionId, token, listOf(candidate("tx-b")), pageOffset = 100, hasMore = false),
                ),
            )
        assertEquals(listOf(TransactionId("tx-a"), TransactionId("tx-b")), appended.refundCandidates.rows.map { it.transactionId })
        assertEquals(100, appended.refundCandidates.pageOffset)

        // A failure at the SAME offset keeps every row and surfaces the typed failure.
        val failed =
            assertIs<P503AppState.RouteReplacement>(
                reducer.reduce(
                    appended,
                    P503UiEvent.RouteReplacementRefundCandidatesLanded(transactionId, token, emptyList(), pageOffset = 100, hasMore = false, unavailable = true),
                ),
            )
        assertEquals(2, failed.refundCandidates.rows.size)
        assertTrue(failed.refundCandidates.unavailable)

        // A stale page (older offset) is absorbed whole.
        assertSame(
            appended,
            reducer.reduce(
                appended,
                P503UiEvent.RouteReplacementRefundCandidatesLanded(transactionId, token, listOf(candidate("tx-old")), pageOffset = 50, hasMore = true),
            ),
        )
    }

    @Test
    fun askingForMoreCandidatesStopsAfterTheLastPage() {
        val state = surface()
        val requested = assertIs<P503AppState.RouteReplacement>(reducer.reduce(state, P503UiEvent.RequestRouteReplacementRefundCandidatesMore))
        assertTrue(requested.refundCandidates.loading)
        val loaded =
            assertIs<P503AppState.RouteReplacement>(
                reducer.reduce(
                    requested,
                    P503UiEvent.RouteReplacementRefundCandidatesLanded(transactionId, token, emptyList(), pageOffset = 50, hasMore = false),
                ),
            )
        assertFalse(loaded.refundCandidates.loading)
        assertSame(loaded, reducer.reduce(loaded, P503UiEvent.RequestRouteReplacementRefundCandidatesMore))
    }

    // ---- the per-surface token guard ----

    @Test
    fun everyAsynchronousOutcomeOfAnotherSurfaceInstanceIsAbsorbed() {
        val state = surface(surfaceToken = 7L)
        val other = 8L
        // Another instance's page.
        assertSame(
            state,
            reducer.reduce(
                state,
                P503UiEvent.RouteReplacementRefundCandidatesLanded(transactionId, other, listOf(candidate("tx-x")), pageOffset = 50, hasMore = true),
            ),
        )
        // Another instance's result.
        val resultEvent = P503UiEvent.RouteReplacementResult(transactionId, other, ImportRouteReplacementResult.Replaced(receipt()))
        assertSame(state, reducer.reduce(state, resultEvent))
        // Another instance's unknown marker / graph change.
        assertSame(state, reducer.reduce(state, P503UiEvent.RouteReplacementCommitUnresolved(transactionId, other)))
        assertSame(state, reducer.reduce(state, P503UiEvent.RouteReplacementLostGeneration(transactionId, other)))
        // Another instance's preview refresh.
        assertSame(state, reducer.reduce(state, P503UiEvent.RouteReplacementPreviewRefreshed(transactionId, other, preview())))
        // Another instance's read-back outcomes.
        assertSame(
            state,
            reducer.reduce(
                state,
                P503UiEvent.RouteReplacementReadbackLanded(transactionId, other, successDetail()),
            ),
        )
        assertSame(state, reducer.reduce(state, P503UiEvent.RouteReplacementReadbackFailed(transactionId, other)))
        // Another TRANSACTION's outcome is absorbed too, even under the right token.
        assertSame(
            state,
            reducer.reduce(state, P503UiEvent.RouteReplacementResult(TransactionId("tx-other"), 7L, ImportRouteReplacementResult.Replaced(receipt()))),
        )
    }

    // ---- absorption and the frozen ISE path ----

    @Test
    fun theWholeFamilyIsAbsorbedOutsideItsDesignedStates() {
        val overview = overview()
        assertSame(overview, reducer.reduce(overview, P503UiEvent.CloseRouteReplacement))
        assertSame(overview, reducer.reduce(overview, P503UiEvent.RequestRouteReplacementRefundCandidatesMore))
        assertSame(overview, reducer.reduce(overview, P503UiEvent.ConfirmRouteReplacement(requestId)))
        assertSame(
            overview,
            reducer.reduce(overview, P503UiEvent.RouteReplacementRefundCandidatesLanded(transactionId, token, emptyList(), pageOffset = 50, hasMore = false)),
        )
        assertSame(
            overview,
            reducer.reduce(overview, P503UiEvent.RouteReplacementReadbackLanded(transactionId, token, successDetail())),
        )
        assertSame(overview, reducer.reduce(overview, P503UiEvent.RouteReplacementReadbackFailed(transactionId, token)))
        assertSame(overview, reducer.reduce(overview, P503UiEvent.RouteReplacementCommitUnresolved(transactionId, token)))
        assertSame(overview, reducer.reduce(overview, P503UiEvent.RouteReplacementLostGeneration(transactionId, token)))
        assertSame(overview, reducer.reduce(overview, P503UiEvent.RetryRouteReplacementStatusCheck(transactionId, token, RouteReplacementCheckOutcome.ABSENT)))
        assertSame(overview, reducer.reduce(overview, P503UiEvent.RouteReplacementPreviewRefreshed(transactionId, token, preview())))
        assertSame(overview, reducer.reduce(overview, P503UiEvent.SelectRouteReplacementDestinationAccount(otherAccount)))
        assertSame(overview, reducer.reduce(overview, P503UiEvent.SelectRouteReplacementOriginal(TransactionId("tx-original"))))
    }

    @Test
    fun exitStaysTheFrozenIseOnTheReplacementSurface() {
        assertFailsWith<IllegalStateException> {
            reducer.reduce(surface(), P503UiEvent.Exit)
        }
    }
}
