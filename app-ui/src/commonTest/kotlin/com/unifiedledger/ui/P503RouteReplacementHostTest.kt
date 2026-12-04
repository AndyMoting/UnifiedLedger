package com.unifiedledger.ui

import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRouteReplacementPreview
import com.unifiedledger.application.ImportRouteReplacementPreviewDirection
import com.unifiedledger.application.ImportRouteReplacementPreviewLeg
import com.unifiedledger.application.ImportRouteReplacementPreviewLegRole
import com.unifiedledger.application.ImportRouteReplacementPreviewOffer
import com.unifiedledger.application.ImportRouteReplacementReceipt
import com.unifiedledger.application.ImportRouteReplacementRequest
import com.unifiedledger.application.ImportRouteReplacementResult
import com.unifiedledger.application.LedgerCurrentState
import com.unifiedledger.application.ManualTransferOptions
import com.unifiedledger.application.ManualTransferOptionsProvider
import com.unifiedledger.application.PaymentAccountOption
import com.unifiedledger.application.RouteReplacementDiagnostics
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionVersionId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * D-372 batch 4 host-decision vectors (recovery §14-15).
 *
 * The Compose host itself (`P503App`) has no JVM harness, so its load-bearing seams are pure
 * functions and are pinned here: the five-probe composition gate (a root that wires the write but not
 * the resolver never offers the surface), the confirm gate matrix the screen and the reducer share
 * (including the submit-in-flight vs UNKNOWN distinction), the retained-snapshot lifecycle that now
 * SURVIVES a receipt and a read-back failure and is released only when the surface is left, the
 * per-surface token mint, the raw page-offset arithmetic of the bounded refundable-original read, and
 * the commit-outcome family the generation-checked submit lands through.
 */
class P503RouteReplacementHostTest {
    private val ledgerId = LedgerId("ledger-local-test")
    private val transactionId = TransactionId("tx-route-1")
    private val versionId = TransactionVersionId("version-route-1")
    private val candidateId = ImportCandidateId("candidate-route-1")
    private val observedAccount = AccountId("asset-observed")
    private val otherAccount = AccountId("asset-other")
    private val requestId = ImportRequestId("request-route-1")

    private fun overview(): P503AppState.OverviewEmpty = P503AppState.OverviewEmpty(LedgerCurrentState(ledgerId, transactions = emptyList(), balances = emptyList()))

    private fun preview(): ImportRouteReplacementPreview =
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
            direction = ImportRouteReplacementPreviewDirection.OUT,
            legs =
                listOf(
                    ImportRouteReplacementPreviewLeg(
                        accountId = observedAccount,
                        amountMinor = -10000L,
                        currencyCode = "CNY",
                        currencyPrecision = 2,
                        role = ImportRouteReplacementPreviewLegRole.OWNED_REAL_ASSET,
                    ),
                    ImportRouteReplacementPreviewLeg(
                        accountId = AccountId("category-expense"),
                        amountMinor = 10000L,
                        currencyCode = "CNY",
                        currencyPrecision = 2,
                        role = ImportRouteReplacementPreviewLegRole.COUNTERPART,
                    ),
                ),
            offer = ImportRouteReplacementPreviewOffer.CompleteOwnTransfer(fixedFromAccountId = observedAccount, fixedToAccountId = null),
        )

    private fun request(): ImportRouteReplacementRequest =
        ImportRouteReplacementRequest(
            identity = com.unifiedledger.application.ImportRequestIdentity(ledgerId, requestId),
            candidateId = candidateId,
            expectedContentHash = "content-hash-1",
            expectedLatestRouteSequence = 1,
            expectedCurrentVersionId = versionId,
            target =
                com.unifiedledger.application.ImportRouteReplacementTarget
                    .CompleteOwnTransfer(observedAccount, otherAccount),
            createdAt = "2026-03-15T02:00:01Z",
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

    private fun surface(
        preview: ImportRouteReplacementPreview? = preview(),
        target: RouteReplacementTargetDraft = RouteReplacementTargetDraft.Transfer(destinationAccountId = otherAccount),
        targetOptions: RouteReplacementTargetOptions =
            RouteReplacementTargetOptions.Loaded(
                listOf(PaymentAccountOption(otherAccount, CurrencyUnit("CNY", 2), "储蓄卡")),
            ),
        submitting: Boolean = false,
        submitUnknown: Boolean = false,
        stale: Boolean = false,
        readbackFailed: Boolean = false,
        receipt: ImportRouteReplacementReceipt? = null,
        surfaceToken: Long = 7L,
    ): P503AppState.RouteReplacement =
        P503AppState.RouteReplacement(
            overview = overview(),
            transactionId = transactionId,
            surfaceToken = surfaceToken,
            graphGeneration = 3,
            preview = preview,
            targetOptions = targetOptions,
            target = target,
            submitting = submitting,
            submitUnknown = submitUnknown,
            stale = stale,
            readbackFailed = readbackFailed,
            receipt = receipt,
        )

    private fun frozen(surfaceToken: Long = 7L): RouteReplacementFrozenRequest = RouteReplacementFrozenRequest(request(), surfaceToken, expectedGeneration = 3)

    @Test
    fun theSurfaceIsOfferedOnlyWhenAllFiveWiringProbesArePresent() {
        val fullyWired =
            LedgerSurfaces(
                importRouteReplacementPreview = true,
                routeReplacementCommit = true,
                routeReplacementFormalIdSource = true,
                routeReplacementRequestIdSource = true,
                routeReplacementRecovery = true,
            )
        assertTrue(fullyWired.routeReplacement)
        // Each missing probe keeps the whole surface closed (a write without a resolver is never
        // offered: an Unknown outcome must always be checkable by hand).
        assertFalse(fullyWired.copy(importRouteReplacementPreview = false).routeReplacement)
        assertFalse(fullyWired.copy(routeReplacementCommit = false).routeReplacement)
        assertFalse(fullyWired.copy(routeReplacementFormalIdSource = false).routeReplacement)
        assertFalse(fullyWired.copy(routeReplacementRequestIdSource = false).routeReplacement)
        assertFalse(fullyWired.copy(routeReplacementRecovery = false).routeReplacement)
        assertFalse(LedgerSurfaces().routeReplacement)
    }

    @Test
    fun theConfirmGateNeedsAnAvailablePreviewACompletedTargetAndNoFinishedState() {
        assertTrue(routeReplacementCanConfirm(surface()))
        assertFalse(routeReplacementCanConfirm(surface(target = RouteReplacementTargetDraft.None)))
        assertFalse(routeReplacementCanConfirm(surface(preview = null)))
        assertFalse(routeReplacementCanConfirm(surface(submitting = true)))
        // A still-pending submit and an UNKNOWN outcome are both closed to a new commit.
        assertFalse(routeReplacementCanConfirm(surface(submitUnknown = true)))
        assertFalse(routeReplacementCanConfirm(surface(stale = true)))
        assertFalse(routeReplacementCanConfirm(surface(readbackFailed = true)))
        assertFalse(routeReplacementCanConfirm(surface(receipt = receipt())))
        // A draft naming the observed account does not complete the offer.
        assertFalse(routeReplacementCanConfirm(surface(target = RouteReplacementTargetDraft.Transfer(destinationAccountId = observedAccount))))
        // The transfer shape is only confirmable from a SUCCESSFUL options read: the on-open loading
        // state and a failed read both keep the button closed.
        assertFalse(routeReplacementCanConfirm(surface(targetOptions = RouteReplacementTargetOptions.NotLoaded)))
        assertFalse(routeReplacementCanConfirm(surface(targetOptions = RouteReplacementTargetOptions.Unavailable)))
        // MEMBERSHIP: a target that is not in the loaded eligible projection is refused even when the
        // shape is complete (arbitrary/stale/unowned/wrong-currency account id).
        assertFalse(
            routeReplacementCanConfirm(
                surface(target = RouteReplacementTargetDraft.Transfer(destinationAccountId = AccountId("account-not-loaded"))),
            ),
        )
        // A refund original outside the loaded candidate rows is refused too.
        assertFalse(
            routeReplacementCanConfirm(
                surface(
                    preview = refundPreview(),
                    target = RouteReplacementTargetDraft.LinkedRefund(originalTransactionId = TransactionId("tx-not-loaded")),
                ),
            ),
        )
    }

    /** A linked-refund preview whose arrival is a POSITIVE owned real ASSET leg. */
    private fun refundPreview(): ImportRouteReplacementPreview =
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
            direction = ImportRouteReplacementPreviewDirection.IN,
            legs =
                listOf(
                    ImportRouteReplacementPreviewLeg(
                        role = ImportRouteReplacementPreviewLegRole.OWNED_REAL_ASSET,
                        accountId = observedAccount,
                        amountMinor = 20000L,
                        currencyCode = "CNY",
                        currencyPrecision = 2,
                    ),
                ),
            offer = ImportRouteReplacementPreviewOffer.LinkedRefund(destinationAccountId = observedAccount),
        )

    private fun refundSurface(targetOptions: RouteReplacementTargetOptions): P503AppState.RouteReplacement =
        P503AppState.RouteReplacement(
            overview = overview(),
            transactionId = transactionId,
            surfaceToken = 7L,
            graphGeneration = 3,
            preview = refundPreview(),
            targetOptions = targetOptions,
        )

    @Test
    fun theFrozenRequestSurvivesTheReceiptAndTheReadbackFailureAndIsReleasedOnlyWhenLeaving() {
        val frozen = frozen()
        // Confirm / pending / unknown / receipt landed / read-back failed: ALL keep the full request,
        // so the manual re-check still runs against the very same frozen body after a receipt.
        assertSame(frozen, retainedRouteReplacementRequestAfterLanding(frozen, surface(submitting = true)))
        assertSame(frozen, retainedRouteReplacementRequestAfterLanding(frozen, surface(submitting = true, submitUnknown = true)))
        assertSame(frozen, retainedRouteReplacementRequestAfterLanding(frozen, surface(receipt = receipt())))
        assertSame(
            frozen,
            retainedRouteReplacementRequestAfterLanding(frozen, surface(receipt = receipt(), readbackFailed = true)),
        )
        // Leaving the surface, a DIFFERENT surface instance, or a state where nothing can need the
        // snapshot any more (a proven no-write / a cleared request with no receipt) releases it.
        assertNull(retainedRouteReplacementRequestAfterLanding(frozen, overview()))
        assertNull(retainedRouteReplacementRequestAfterLanding(frozen, surface(surfaceToken = 8L)))
        assertNull(retainedRouteReplacementRequestAfterLanding(frozen, surface()))
        assertNull(retainedRouteReplacementRequestAfterLanding(null, surface(submitting = true)))
    }

    @Test
    fun theFacadeWiringProbeSeparatesAnUnwiredOptionsProviderFromARealOne() {
        // The empty fallback provider keeps legacy constructions compiling but is NOT wiring: the
        // route-replacement options read must answer Unavailable, never "an empty directory".
        assertFalse(minimalP503LedgerFacade().transferOptionsWired)
        assertTrue(
            minimalP503LedgerFacade(
                baseTransferOptionsProvider = ManualTransferOptionsProvider { ManualTransferOptions(emptyList(), emptyList()) },
            ).transferOptionsWired,
        )
    }

    @Test
    fun thePreviewReadIsAcceptedOnlyOnTheDetailGenerationAndOnlyWhileStillCurrent() {
        assertTrue(routeReplacementPreviewReadAccepted(detailGeneration = 3, leaseGeneration = 3, stillCurrent = true))
        // A graph switch between the synchronous detail read and the async preview read: the preview
        // belongs to another graph and may never pair with graph A's detail.
        assertFalse(routeReplacementPreviewReadAccepted(detailGeneration = 3, leaseGeneration = 4, stillCurrent = true))
        // The detail generation was current when the preview ran but is superseded at landing time.
        assertFalse(routeReplacementPreviewReadAccepted(detailGeneration = 3, leaseGeneration = 3, stillCurrent = false))
        assertFalse(routeReplacementPreviewReadAccepted(detailGeneration = 3, leaseGeneration = 4, stillCurrent = false))
    }

    @Test
    fun theSurfaceTokenSequenceIsMonotonicAndNeverReused() {
        val sequence = RouteReplacementSurfaceSequence()
        val first = sequence.next()
        val second = sequence.next()
        assertEquals(1L, first)
        assertEquals(2L, second)
        assertTrue(second > first)
    }

    @Test
    fun theCandidatePageOffsetCountsRawRowsAndAdvancesByTheFrozenPageSize() {
        assertEquals(ROUTE_REPLACEMENT_CANDIDATE_PAGE_SIZE, routeReplacementNextPageOffset(0))
        assertEquals(100, routeReplacementNextPageOffset(50))
        assertEquals(100, routeReplacementNextPageOffset(ROUTE_REPLACEMENT_CANDIDATE_PAGE_SIZE))
    }

    @Test
    fun theLandingReceiptIsTheOnlyThingThatArmsTheSuccessReadBack() {
        assertEquals(receipt(), importRouteReplacementReceiptOf(ImportRouteReplacementResult.Replaced(receipt())))
        assertNull(
            importRouteReplacementReceiptOf(
                ImportRouteReplacementResult.Rejected(RouteReplacementDiagnostics.targetInvalid(candidateId)),
            ),
        )
    }

    @Test
    fun theOptionsRefreshEscapeIsShownOnlyForAFailedTransferProjection() {
        assertTrue(routeReplacementOptionsRefreshVisible(surface(targetOptions = RouteReplacementTargetOptions.Unavailable)))
        // Loading is not a failure, and a loaded projection has nothing to re-read.
        assertFalse(routeReplacementOptionsRefreshVisible(surface(targetOptions = RouteReplacementTargetOptions.NotLoaded)))
        assertFalse(
            routeReplacementOptionsRefreshVisible(
                surface(targetOptions = RouteReplacementTargetOptions.Loaded(emptyList())),
            ),
        )
        // In flight / unknown / finished: the escape is hidden.
        assertFalse(
            routeReplacementOptionsRefreshVisible(
                surface(targetOptions = RouteReplacementTargetOptions.Unavailable, submitting = true),
            ),
        )
        assertFalse(
            routeReplacementOptionsRefreshVisible(
                surface(targetOptions = RouteReplacementTargetOptions.Unavailable, submitUnknown = true),
            ),
        )
        assertFalse(
            routeReplacementOptionsRefreshVisible(
                surface(targetOptions = RouteReplacementTargetOptions.Unavailable, receipt = receipt()),
            ),
        )
        // A linked-refund surface never shows an ACCOUNT error/escape.
        assertFalse(routeReplacementOptionsRefreshVisible(refundSurface(targetOptions = RouteReplacementTargetOptions.Unavailable)))
    }

    @Test
    fun theReadEpochIsStrictlyIncreasingForOverlappingReads() {
        val epochs = RouteReplacementReadEpochSequence()
        val first = epochs.next()
        val second = epochs.next()
        val third = epochs.next()
        assertTrue(first < second)
        assertTrue(second < third)
    }

    @Test
    fun theRecheckFlightDropsADuplicateAndIsReusableAfterEveryRelease() {
        val flight = RouteReplacementRecheckFlight()
        assertTrue(flight.tryAcquire())
        // A concurrent duplicate is dropped until the in-flight check settles.
        assertFalse(flight.tryAcquire())
        // The release path (normal landing, pre-launch throw, cancellation) must always re-open it.
        flight.release()
        assertTrue(flight.tryAcquire())
        flight.release()
        // Double release is harmless (the lock is a boolean, not a counter).
        flight.release()
        assertTrue(flight.tryAcquire())
    }

    @Test
    fun aThrowingReadAttemptBecomesAFailedLandingAndCancellationStillPropagates() {
        assertEquals("value", routeReplacementReadAttempt { "value" })
        // Any ordinary exception answers null, so the caller always dispatches the FAILED landing
        // instead of leaving the surface at "reading".
        assertNull(routeReplacementReadAttempt<String> { throw IllegalStateException("boom") })
        // Cancellation is rethrown untouched — never converted into a read-back failure.
        var cancelled = false
        try {
            routeReplacementReadAttempt<String> { throw kotlinx.coroutines.CancellationException("stop") }
        } catch (failure: kotlinx.coroutines.CancellationException) {
            cancelled = true
        }
        assertTrue(cancelled)
    }

    @Test
    fun theReadbackRetryIsOfferedOnlyAfterALandedButUnreadReceipt() {
        val receipt = receipt()
        assertTrue(routeReplacementReadbackRetryAllowed(surface(receipt = receipt, readbackFailed = true)))
        // Without a receipt nothing landed: there is no read-back to retry.
        assertFalse(routeReplacementReadbackRetryAllowed(surface(readbackFailed = true)))
        // While a submit is pending or its outcome is still unknown the retry is closed.
        assertFalse(routeReplacementReadbackRetryAllowed(surface(receipt = receipt, readbackFailed = true, submitting = true)))
        assertFalse(routeReplacementReadbackRetryAllowed(surface(receipt = receipt, readbackFailed = true, submitUnknown = true)))
        // A healthy landed receipt (no failure) has nothing to retry.
        assertFalse(routeReplacementReadbackRetryAllowed(surface(receipt = receipt)))
    }

    @Test
    fun theCommitOutcomeFamilyKeepsGenerationChangedAndUnresolvedDistinct() {
        val landed = RouteReplacementCommitOutcome.Landed(ImportRouteReplacementResult.Replaced(receipt()))
        assertTrue(landed is RouteReplacementCommitOutcome.Landed)
        assertEquals(
            ImportRouteReplacementResult.Replaced(receipt()),
            (landed as RouteReplacementCommitOutcome.Landed).result,
        )
        assertFalse(RouteReplacementCommitOutcome.GenerationChanged == RouteReplacementCommitOutcome.Unresolved)
    }
}
