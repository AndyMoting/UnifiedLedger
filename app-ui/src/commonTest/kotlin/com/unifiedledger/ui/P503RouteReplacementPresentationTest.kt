package com.unifiedledger.ui

import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRouteReplacementCommitResolution
import com.unifiedledger.application.ImportRouteReplacementPreview
import com.unifiedledger.application.ImportRouteReplacementPreviewDirection
import com.unifiedledger.application.ImportRouteReplacementPreviewFailure
import com.unifiedledger.application.ImportRouteReplacementPreviewLeg
import com.unifiedledger.application.ImportRouteReplacementPreviewLegRole
import com.unifiedledger.application.ImportRouteReplacementPreviewOffer
import com.unifiedledger.application.ImportRouteReplacementPreviewReason
import com.unifiedledger.application.ImportRouteReplacementPreviewResult
import com.unifiedledger.application.ImportRouteReplacementReceipt
import com.unifiedledger.application.ImportRouteReplacementResult
import com.unifiedledger.application.ImportRouteReplacementTarget
import com.unifiedledger.application.ManualRefundCandidate
import com.unifiedledger.application.ManualTransferOptions
import com.unifiedledger.application.PaymentAccountOption
import com.unifiedledger.application.TransactionDetail
import com.unifiedledger.application.TransactionDetailResult
import com.unifiedledger.application.TransactionVersionHistory
import com.unifiedledger.application.TransactionVersionHistoryResult
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.PostingSetId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionTimes
import com.unifiedledger.domain.TransactionVersion
import com.unifiedledger.domain.TransactionVersionId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * D-372 batch 4 (recovery §14-15) presentation-decision vectors.
 *
 * app-ui has no Compose harness, so the load-bearing rules of the route-replacement surface are pure
 * functions and are asserted here: the HOME-only entry gate (the frozen `DetailSubSurfaceEntries`
 * triple is ANDed, never extended), the fixed-vs-chosen leg split of both approved shapes, the
 * same-currency/capacity filters of the two pickers (with the reviewer-required
 * unavailable-vs-empty distinction and the hasMore-aware empty copy), the frozen request builder, the
 * lost-commit result mapping, the READ-BACK COMPLETENESS verification, and the retained-snapshot
 * lifecycle. All data is anonymous synthetic with fixed instants; no Compose API is used.
 */
class P503RouteReplacementPresentationTest {
    private val ledgerId = LedgerId("ledger-local-test")
    private val cny = CurrencyUnit("CNY", 2)
    private val transactionId = TransactionId("tx-route-1")
    private val versionId = TransactionVersionId("version-route-1")
    private val replacementVersionId = TransactionVersionId("version-replacement")
    private val candidateId = ImportCandidateId("candidate-route-1")
    private val observedAccount = AccountId("asset-observed")
    private val otherAccount = AccountId("asset-other")
    private val foreignAccount = AccountId("asset-usd")
    private val statisticsAt = Instant.parse("2026-03-15T02:00:00Z")

    // ---- fixtures ----

    private fun preview(
        offer: ImportRouteReplacementPreviewOffer,
        direction: ImportRouteReplacementPreviewDirection = ImportRouteReplacementPreviewDirection.OUT,
        assetMinor: Long = -10000L,
        routeSequence: Int = 1,
    ): ImportRouteReplacementPreview {
        val assetLeg =
            ImportRouteReplacementPreviewLeg(
                accountId = observedAccount,
                amountMinor = assetMinor,
                currencyCode = "CNY",
                currencyPrecision = 2,
                role = ImportRouteReplacementPreviewLegRole.OWNED_REAL_ASSET,
            )
        val counterpart =
            ImportRouteReplacementPreviewLeg(
                accountId = AccountId("category-expense"),
                amountMinor = -assetMinor,
                currencyCode = "CNY",
                currencyPrecision = 2,
                role = ImportRouteReplacementPreviewLegRole.COUNTERPART,
            )
        return ImportRouteReplacementPreview(
            candidateId = candidateId,
            transactionId = transactionId,
            candidateKind = "ordinary_flow",
            providerFormat = "wechat-xlsx",
            sourceId = "source-1",
            sourceRouteKind = null,
            currentVersionId = versionId,
            expectedContentHash = "content-hash-1",
            authorizedRouteSequence = routeSequence,
            latestRouteSequence = routeSequence,
            direction = direction,
            legs = listOf(assetLeg, counterpart),
            offer = offer,
        )
    }

    private fun transferOut(): ImportRouteReplacementPreview = preview(ImportRouteReplacementPreviewOffer.CompleteOwnTransfer(fixedFromAccountId = observedAccount, fixedToAccountId = null))

    private fun transferIn(): ImportRouteReplacementPreview =
        preview(
            offer = ImportRouteReplacementPreviewOffer.CompleteOwnTransfer(fixedFromAccountId = null, fixedToAccountId = observedAccount),
            direction = ImportRouteReplacementPreviewDirection.IN,
            assetMinor = 10000L,
        )

    private fun linkedRefund(): ImportRouteReplacementPreview =
        preview(
            offer = ImportRouteReplacementPreviewOffer.LinkedRefund(destinationAccountId = observedAccount),
            direction = ImportRouteReplacementPreviewDirection.IN,
            assetMinor = 10000L,
        )

    private fun detail(currentVersionId: TransactionVersionId = versionId): TransactionDetail =
        TransactionDetail(
            ledgerId = ledgerId,
            transactionId = transactionId,
            currentVersionId = currentVersionId,
            kind = com.unifiedledger.domain.TransactionKind.EXPENSE,
            occurredAt = statisticsAt,
            statisticsAt = statisticsAt,
            note = null,
            legs = emptyList(),
            creationEntry = com.unifiedledger.application.CreationEntry.IMPORT_CREATED,
            reconciliation = com.unifiedledger.application.TransactionReconciliationProjection(emptyList(), null),
        )

    private fun detailSuccess(currentVersionId: TransactionVersionId = versionId): TransactionDetailResult.Success = TransactionDetailResult.Success(detail(currentVersionId))

    private fun versionHistory(
        currentVersionId: TransactionVersionId = replacementVersionId,
        versions: List<TransactionVersionId> = listOf(replacementVersionId),
    ): TransactionVersionHistoryResult.Success =
        TransactionVersionHistoryResult.Success(
            TransactionVersionHistory(
                ledgerId = ledgerId,
                transactionId = transactionId,
                currentVersionId = currentVersionId,
                versions =
                    versions.mapIndexed { index, id ->
                        TransactionVersion(
                            id = id,
                            transactionId = transactionId,
                            versionNumber = index + 1,
                            postingSetId = PostingSetId("posting-set-${index + 1}"),
                            times = TransactionTimes.collapsed(statisticsAt),
                        )
                    },
            ),
        )

    private fun overview(): P503AppState.OverviewEmpty =
        P503AppState.OverviewEmpty(
            com.unifiedledger.application.LedgerCurrentState(ledgerId, transactions = emptyList(), balances = emptyList()),
        )

    private fun accountFlow(): P503AppState.AccountFlow =
        P503AppState.AccountFlow(
            overview = overview(),
            accountId = observedAccount,
            balanceLine = "观察账户 · 资产 · CNY",
            balanceMinorUnits = 0L,
            balanceCurrency = cny,
        )

    private fun accountOption(
        id: AccountId,
        currency: CurrencyUnit = cny,
        label: String = id.value,
    ): PaymentAccountOption = PaymentAccountOption(accountId = id, currency = currency, label = label)

    private fun candidate(
        id: String,
        remainingMinor: Long,
        currency: CurrencyUnit = cny,
    ): ManualRefundCandidate =
        ManualRefundCandidate(
            transactionId = TransactionId(id),
            occurredAt = statisticsAt,
            categoryId = CategoryId("category-food"),
            categoryName = "餐饮",
            structuralCap = Money.ofMinor(20000L, currency),
            remaining = Money.ofMinor(remainingMinor, currency),
        )

    // ---- the entry gate ----

    @Test
    fun theEntryIsOnlyOfferedOnTheHomeEntryWithAWiredSurfaceAnAvailablePreviewAndACapturedGeneration() {
        val available = transferOut()
        assertTrue(routeReplacementEntryVisible(null, wired = true, preview = available, graphGeneration = 3))
        // The frozen triple's edit half is false for every secondary detail: no entry, no read.
        assertFalse(
            routeReplacementEntryVisible(
                TransactionDetailReturnTo.AccountsFlow(accountFlow()),
                wired = true,
                preview = available,
                graphGeneration = 3,
            ),
        )
        // Unwired or unproven: still no entry (never presented as "no eligible target account").
        assertFalse(routeReplacementEntryVisible(null, wired = false, preview = available, graphGeneration = 3))
        assertFalse(routeReplacementEntryVisible(null, wired = true, preview = null, graphGeneration = 3))
        // Fail-closed: a preview whose ledger generation was never captured is not confirmable, so it
        // must not offer an entry at all.
        assertFalse(routeReplacementEntryVisible(null, wired = true, preview = available, graphGeneration = null))
    }

    @Test
    fun confirmationRequiresTheCapturedGenerationAndTheAcceptedTarget() {
        val state =
            P503AppState.RouteReplacement(
                overview = overview(),
                transactionId = TransactionId("tx-observed"),
                surfaceToken = 1L,
                graphGeneration = null,
                preview = transferOut(),
                targetOptions = RouteReplacementTargetOptions.Loaded(listOf(accountOption(observedAccount), accountOption(otherAccount))),
                target = RouteReplacementTargetDraft.Transfer(otherAccount),
            )
        assertFalse(routeReplacementCanConfirm(state))
        assertTrue(routeReplacementCanConfirm(state.copy(graphGeneration = 3)))
    }

    @Test
    fun theAvailablePreviewOfATypedReadIsThePreviewAndEveryOtherAnswerIsAbsent() {
        val available = transferOut()
        assertEquals(available, ImportRouteReplacementPreviewResult.Available(available).availablePreview())
        assertNull(
            ImportRouteReplacementPreviewResult
                .NotOffered(ImportRouteReplacementPreviewReason.NOT_IMPORT_CREATED)
                .availablePreview(),
        )
        assertNull(
            ImportRouteReplacementPreviewResult
                .InvalidRead(ImportRouteReplacementPreviewFailure.CATALOG_UNAVAILABLE)
                .availablePreview(),
        )
    }

    // ---- the fixed/chosen leg split ----

    @Test
    fun aTransferDraftCompletesTheMissingEndpointAndNeverTheObservedAccount() {
        val out = transferOut()
        assertFalse(routeReplacementTargetComplete(out.offer, RouteReplacementTargetDraft.None))
        assertFalse(
            routeReplacementTargetComplete(out.offer, RouteReplacementTargetDraft.Transfer(destinationAccountId = observedAccount)),
        )
        assertTrue(
            routeReplacementTargetComplete(out.offer, RouteReplacementTargetDraft.Transfer(destinationAccountId = otherAccount)),
        )
        val inbound = transferIn()
        assertFalse(
            routeReplacementTargetComplete(inbound.offer, RouteReplacementTargetDraft.Transfer(destinationAccountId = observedAccount)),
        )
        assertTrue(
            routeReplacementTargetComplete(inbound.offer, RouteReplacementTargetDraft.Transfer(destinationAccountId = otherAccount)),
        )
        // A draft of the other shape never completes a transfer offer.
        assertFalse(
            routeReplacementTargetComplete(out.offer, RouteReplacementTargetDraft.LinkedRefund(originalTransactionId = TransactionId("tx-original"))),
        )
    }

    @Test
    fun aLinkedRefundDraftCompletesOnlyTheOriginalExpenseChoice() {
        val offer = linkedRefund().offer
        assertFalse(routeReplacementTargetComplete(offer, RouteReplacementTargetDraft.None))
        assertFalse(
            routeReplacementTargetComplete(offer, RouteReplacementTargetDraft.Transfer(destinationAccountId = otherAccount)),
        )
        assertTrue(
            routeReplacementTargetComplete(offer, RouteReplacementTargetDraft.LinkedRefund(originalTransactionId = TransactionId("tx-original"))),
        )
    }

    @Test
    fun theTransferPickerKeepsTheExactSameCurrencyExcludesTheObservedAccountAndKeepsUnavailableDistinct() {
        val options =
            RouteReplacementTargetOptions.Loaded(
                listOf(
                    accountOption(observedAccount),
                    accountOption(otherAccount, label = "信用卡"),
                    accountOption(foreignAccount, currency = CurrencyUnit("USD", 2), label = "USD 账户"),
                    accountOption(AccountId("asset-jpy"), currency = CurrencyUnit("JPY", 0), label = "JPY 账户"),
                ),
            )
        val choices = routeReplacementTransferChoices(transferOut(), options, observedAccount)
        assertEquals(
            listOf(otherAccount),
            (choices as RouteReplacementTransferChoices.Available).accounts.map { it.accountId },
        )
        // A SUCCESSFUL read with no eligible account is still Available(empty): the screen says
        // "no eligible account" instead of "the read failed".
        val empty =
            routeReplacementTransferChoices(
                transferOut(),
                RouteReplacementTargetOptions.Loaded(listOf(accountOption(observedAccount))),
                observedAccount,
            )
        assertEquals(emptyList(), (empty as RouteReplacementTransferChoices.Available).accounts)
        // An unavailable read is NEVER an empty list: it is its own answer.
        assertEquals(
            RouteReplacementTransferChoices.Unavailable,
            routeReplacementTransferChoices(transferOut(), RouteReplacementTargetOptions.Unavailable, observedAccount),
        )
    }

    @Test
    fun theRefundPickerKeepsOnlyTheSameCurrencyWithRemainingCapacityCoveringTheArrival() {
        val rows =
            listOf(
                candidate("tx-a", remainingMinor = 20000L),
                candidate("tx-b", remainingMinor = 9999L),
                candidate("tx-c", remainingMinor = 10000L),
                candidate("tx-usd", remainingMinor = 50000L, currency = CurrencyUnit("USD", 2)),
            )
        val filtered = routeReplacementRefundCandidates(linkedRefund(), rows)
        // 10000 is the fixed arrival amount: >= covers it, 9999 does not, USD is another currency.
        assertEquals(listOf(TransactionId("tx-a"), TransactionId("tx-c")), filtered.map { it.transactionId })
    }

    @Test
    fun theRefundEmptyCopyNeverClaimsAGlobalNoneWhileMorePagesRemain() {
        val more = RouteReplacementRefundCandidatePage(rows = emptyList(), pageOffset = 50, hasMore = true)
        assertEquals(ROUTE_REPLACEMENT_REFUND_NO_MATCH_ON_LOADED_PAGES_TEXT, routeReplacementRefundEmptyText(more))
        val exhausted = RouteReplacementRefundCandidatePage(rows = emptyList(), pageOffset = 50, hasMore = false)
        assertEquals(ROUTE_REPLACEMENT_REFUND_NO_MATCH_TEXT, routeReplacementRefundEmptyText(exhausted))
        val loading = RouteReplacementRefundCandidatePage(pageOffset = 0, hasMore = true, loading = true)
        assertEquals(ROUTE_REPLACEMENT_REFUND_LOADING_TEXT, routeReplacementRefundEmptyText(loading))
    }

    @Test
    fun theTargetOptionsReadSeparatesUnavailableFromASuccessfullyEmptyDirectory() {
        // An UNWIRED facade is unavailable, even though the fallback provider answers an empty
        // projection: the fallback is not wiring.
        assertEquals(
            RouteReplacementTargetOptions.Unavailable,
            routeReplacementTargetOptionsFrom(wired = false) { ManualTransferOptions(emptyList(), emptyList()) },
        )
        // A provider that cannot answer (missing catalog authority) is unavailable...
        assertEquals(
            RouteReplacementTargetOptions.Unavailable,
            routeReplacementTargetOptionsFrom(wired = true) { null },
        )
        // ...as is a throwing read.
        assertEquals(
            RouteReplacementTargetOptions.Unavailable,
            routeReplacementTargetOptionsFrom(wired = true) { throw IllegalStateException("boom") },
        )
        // Cancellation still propagates (never a synthetic unavailable read).
        var cancelled = false
        try {
            routeReplacementTargetOptionsFrom(wired = true) { throw kotlinx.coroutines.CancellationException("stop") }
        } catch (failure: kotlinx.coroutines.CancellationException) {
            cancelled = true
        }
        assertTrue(cancelled)
        // A REAL empty directory is a successful answer, strictly distinct from unavailable.
        assertEquals(
            RouteReplacementTargetOptions.Loaded(emptyList()),
            routeReplacementTargetOptionsFrom(wired = true) { ManualTransferOptions(emptyList(), emptyList()) },
        )
        // A real directory keeps its accounts.
        assertEquals(
            RouteReplacementTargetOptions.Loaded(listOf(accountOption(otherAccount))),
            routeReplacementTargetOptionsFrom(wired = true) {
                ManualTransferOptions(listOf(accountOption(otherAccount)), emptyList())
            },
        )
    }

    // ---- the frozen request ----

    @Test
    fun theTransferRequestKeepsTheObservedLegAndFreezesThePreviewFacts() {
        val preview = transferOut()
        val request =
            assertNotNull(
                importRouteReplacementRequest(
                    ledgerId = ledgerId,
                    requestId = ImportRequestId("request-route-1"),
                    preview = preview,
                    target = RouteReplacementTargetDraft.Transfer(destinationAccountId = otherAccount),
                    createdAt = "2026-03-15T02:00:01Z",
                    eligibleTransferAccountIds = eligibleTargets,
                    eligibleRefundOriginalIds = eligibleOriginals,
                ),
            )
        assertEquals(observedAccount, (request.target as ImportRouteReplacementTarget.CompleteOwnTransfer).fromAccountId)
        assertEquals(otherAccount, (request.target as ImportRouteReplacementTarget.CompleteOwnTransfer).toAccountId)
        assertEquals("content-hash-1", request.expectedContentHash)
        assertEquals(1, request.expectedLatestRouteSequence)
        assertEquals(versionId, request.expectedCurrentVersionId)
        assertEquals(ledgerId, request.identity.ledgerId)
        assertEquals(ImportRequestId("request-route-1"), request.identity.requestId)
        assertEquals(candidateId, request.candidateId)
        assertEquals("2026-03-15T02:00:01Z", request.createdAt)
    }

    @Test
    fun theInboundTransferRequestSwapsTheFixedAndChosenEndpoints() {
        val request =
            assertNotNull(
                importRouteReplacementRequest(
                    ledgerId = ledgerId,
                    requestId = ImportRequestId("request-route-2"),
                    preview = transferIn(),
                    target = RouteReplacementTargetDraft.Transfer(destinationAccountId = otherAccount),
                    createdAt = "2026-03-15T02:00:01Z",
                    eligibleTransferAccountIds = eligibleTargets,
                    eligibleRefundOriginalIds = eligibleOriginals,
                ),
            )
        val target = request.target as ImportRouteReplacementTarget.CompleteOwnTransfer
        assertEquals(otherAccount, target.fromAccountId)
        assertEquals(observedAccount, target.toAccountId)
    }

    @Test
    fun theLinkedRefundRequestKeepsTheArrivalLegAndTakesTheChosenOriginal() {
        val request =
            assertNotNull(
                importRouteReplacementRequest(
                    ledgerId = ledgerId,
                    requestId = ImportRequestId("request-route-3"),
                    preview = linkedRefund(),
                    target = RouteReplacementTargetDraft.LinkedRefund(originalTransactionId = TransactionId("tx-original")),
                    createdAt = "2026-03-15T02:00:01Z",
                    eligibleTransferAccountIds = eligibleTargets,
                    eligibleRefundOriginalIds = eligibleOriginals,
                ),
            )
        val target = request.target as ImportRouteReplacementTarget.LinkedRefund
        assertEquals(observedAccount, target.destinationAccountId)
        assertEquals(TransactionId("tx-original"), target.originalTransactionId)
    }

    @Test
    fun theRequestBuilderRefusesAWrongShapeDraftOrAMissingFixedSide() {
        assertNull(
            importRouteReplacementRequest(
                ledgerId = ledgerId,
                requestId = ImportRequestId("request-route-4"),
                preview = transferOut(),
                target = RouteReplacementTargetDraft.None,
                createdAt = "2026-03-15T02:00:01Z",
                eligibleTransferAccountIds = eligibleTargets,
                eligibleRefundOriginalIds = eligibleOriginals,
            ),
        )
        // A transfer offer whose draft names the observed account again is refused (no self transfer).
        assertNull(
            importRouteReplacementRequest(
                ledgerId = ledgerId,
                requestId = ImportRequestId("request-route-5"),
                preview = transferOut(),
                target = RouteReplacementTargetDraft.Transfer(destinationAccountId = observedAccount),
                createdAt = "2026-03-15T02:00:01Z",
                eligibleTransferAccountIds = eligibleTargets,
                eligibleRefundOriginalIds = eligibleOriginals,
            ),
        )
        // A draft of the other shape never becomes a request.
        assertNull(
            importRouteReplacementRequest(
                ledgerId = ledgerId,
                requestId = ImportRequestId("request-route-6"),
                preview = linkedRefund(),
                target = RouteReplacementTargetDraft.Transfer(destinationAccountId = otherAccount),
                createdAt = "2026-03-15T02:00:01Z",
                eligibleTransferAccountIds = eligibleTargets,
                eligibleRefundOriginalIds = eligibleOriginals,
            ),
        )
    }

    @Test
    fun theRequestBuilderRefusesATargetThatIsNotInTheEligibleSet() {
        // An arbitrary/stale/unowned account id (never shown in the loaded projection) is refused.
        assertNull(
            importRouteReplacementRequest(
                ledgerId = ledgerId,
                requestId = ImportRequestId("request-route-7"),
                preview = transferOut(),
                target = RouteReplacementTargetDraft.Transfer(destinationAccountId = AccountId("account-not-loaded")),
                createdAt = "2026-03-15T02:00:01Z",
                eligibleTransferAccountIds = eligibleTargets,
                eligibleRefundOriginalIds = eligibleOriginals,
            ),
        )
        // A refund original outside the loaded candidate rows is refused.
        assertNull(
            importRouteReplacementRequest(
                ledgerId = ledgerId,
                requestId = ImportRequestId("request-route-8"),
                preview = linkedRefund(),
                target = RouteReplacementTargetDraft.LinkedRefund(originalTransactionId = TransactionId("tx-not-loaded")),
                createdAt = "2026-03-15T02:00:01Z",
                eligibleTransferAccountIds = eligibleTargets,
                eligibleRefundOriginalIds = eligibleOriginals,
            ),
        )
        // An empty eligible set refuses even a shape-legal draft.
        assertNull(
            importRouteReplacementRequest(
                ledgerId = ledgerId,
                requestId = ImportRequestId("request-route-9"),
                preview = transferOut(),
                target = RouteReplacementTargetDraft.Transfer(destinationAccountId = otherAccount),
                createdAt = "2026-03-15T02:00:01Z",
                eligibleTransferAccountIds = emptySet(),
                eligibleRefundOriginalIds = emptySet(),
            ),
        )
    }

    private val eligibleTargets: Set<AccountId> = setOf(otherAccount)
    private val eligibleOriginals: Set<TransactionId> = setOf(TransactionId("tx-original"))

    // ---- lost-commit mapping ----

    private fun receipt(): ImportRouteReplacementReceipt =
        ImportRouteReplacementReceipt(
            requestId = ImportRequestId("request-route-1"),
            candidateId = candidateId,
            transactionId = transactionId,
            versionId = replacementVersionId,
            routeSequence = 2,
            routeKindStorage = com.unifiedledger.application.IMPORT_ROUTE_REPLACEMENT_TRANSFER_ROUTE_KIND,
        )

    private fun retainedRequest() =
        assertNotNull(
            importRouteReplacementRequest(
                ledgerId = ledgerId,
                requestId = ImportRequestId("request-route-1"),
                preview = transferOut(),
                target = RouteReplacementTargetDraft.Transfer(destinationAccountId = otherAccount),
                createdAt = "2026-03-15T02:00:01Z",
                eligibleTransferAccountIds = eligibleTargets,
                eligibleRefundOriginalIds = eligibleOriginals,
            ),
        )

    @Test
    fun aMatchingReceiptIsTheOriginalSuccessAndConflictIsTheIdentityConflict() {
        val request = retainedRequest()
        val recovered =
            assertNotNull(
                routeReplacementResultFromResolution(
                    request,
                    ImportRouteReplacementCommitResolution.MatchingReceipt(receipt()),
                ),
            )
        val noChange = recovered as ImportRouteReplacementResult.NoChange
        assertEquals(receipt(), noChange.receipt)
        assertEquals(com.unifiedledger.application.IMPORT_ROUTE_REPLACEMENT_NO_CHANGE_REASON_CODE, noChange.reasonCode)

        val conflict =
            assertNotNull(
                routeReplacementResultFromResolution(request, ImportRouteReplacementCommitResolution.SnapshotConflict),
            ) as ImportRouteReplacementResult.Rejected
        assertEquals("SPINE_REQUEST_IDENTITY_CONFLICT", conflict.diagnostic.code)
        assertEquals(ImportRequestId("request-route-1"), conflict.diagnostic.location.requestId)

        // Unknown stays unknown: no result event, so the caller keeps its marker and the same request.
        assertNull(routeReplacementResultFromResolution(request, ImportRouteReplacementCommitResolution.Absent))
        assertNull(routeReplacementResultFromResolution(request, ImportRouteReplacementCommitResolution.Unavailable))
    }

    @Test
    fun theManualRecheckLandsOnTheSurfacesOwnEventsStampedWithItsIdentityAndNeverMintsANewId() {
        val request = retainedRequest()
        val recovered =
            routeReplacementRecheckEvent(transactionId, surfaceToken = 7L, retained = request) {
                ImportRouteReplacementCommitResolution.MatchingReceipt(receipt())
            }
        assertTrue(recovered is P503UiEvent.RouteReplacementResult)
        val result = recovered as P503UiEvent.RouteReplacementResult
        assertEquals(transactionId, result.transactionId)
        assertEquals(7L, result.surfaceToken)
        assertEquals(
            ImportRequestId("request-route-1"),
            (result.result as ImportRouteReplacementResult.NoChange).receipt.requestId,
        )
        val conflict =
            routeReplacementRecheckEvent(transactionId, 7L, request) { ImportRouteReplacementCommitResolution.SnapshotConflict }
                as P503UiEvent.RouteReplacementResult
        assertEquals(ImportRequestId("request-route-1"), (conflict.result as ImportRouteReplacementResult.Rejected).diagnostic.location.requestId)
        assertEquals(
            P503UiEvent.RetryRouteReplacementStatusCheck(transactionId, 7L, RouteReplacementCheckOutcome.ABSENT),
            routeReplacementRecheckEvent(transactionId, 7L, request) { ImportRouteReplacementCommitResolution.Absent },
        )
        assertEquals(
            P503UiEvent.RetryRouteReplacementStatusCheck(transactionId, 7L, RouteReplacementCheckOutcome.UNAVAILABLE),
            routeReplacementRecheckEvent(transactionId, 7L, request) { ImportRouteReplacementCommitResolution.Unavailable },
        )
        // A check that cannot run keeps the still-UNKNOWN marker and stays token-guarded; it is never
        // reported as "graph changed"/"not sent".
        assertEquals(
            P503UiEvent.RetryRouteReplacementStatusCheck(transactionId, 7L, RouteReplacementCheckOutcome.UNAVAILABLE),
            routeReplacementUncheckableEvent(transactionId, 7L),
        )
    }

    @Test
    fun theReceiptOfALandingIsNullForEveryNonLandingResult() {
        assertEquals(receipt(), importRouteReplacementReceiptOf(ImportRouteReplacementResult.Replaced(receipt())))
        assertEquals(receipt(), importRouteReplacementReceiptOf(ImportRouteReplacementResult.NoChange(receipt(), "equivalent_replay")))
        assertNull(
            importRouteReplacementReceiptOf(
                ImportRouteReplacementResult.Rejected(
                    com.unifiedledger.application.RouteReplacementDiagnostics
                        .targetInvalid(candidateId),
                ),
            ),
        )
    }

    // ---- read-back completeness ----

    @Test
    fun theReadbackIsVerifiedOnlyWhenEveryReadAnswersOnThePostReplacementVersion() {
        // The good path: the fresh detail already carries the appended version, the history has it,
        // and the annotation read answered.
        assertTrue(
            routeReplacementReadbackVerified(
                transactionId = transactionId,
                expectedVersionId = replacementVersionId,
                detail = detailSuccess(replacementVersionId),
                annotationHistory = emptyList(),
                versionHistory = versionHistory(),
            ),
        )
        // A stale read shows the PRE-replacement current version: not a read-back.
        assertFalse(
            routeReplacementReadbackVerified(transactionId, replacementVersionId, detailSuccess(versionId), emptyList(), versionHistory()),
        )
        // Another transaction's detail payload: not a read-back.
        assertFalse(
            routeReplacementReadbackVerified(
                transactionId = transactionId,
                expectedVersionId = replacementVersionId,
                detail = TransactionDetailResult.Success(detail(replacementVersionId).copy(transactionId = TransactionId("tx-other"))),
                annotationHistory = emptyList(),
                versionHistory = versionHistory(),
            ),
        )
        // A null/unavailable annotation history is a failure, never "empty".
        assertFalse(
            routeReplacementReadbackVerified(transactionId, replacementVersionId, detailSuccess(replacementVersionId), null, versionHistory()),
        )
        // Every non-Success history is a failure.
        assertFalse(
            routeReplacementReadbackVerified(
                transactionId,
                replacementVersionId,
                detailSuccess(replacementVersionId),
                emptyList(),
                TransactionVersionHistoryResult.Unavailable,
            ),
        )
        // A history whose current pointer/chain does not contain the appended version is malformed.
        assertFalse(
            routeReplacementReadbackVerified(
                transactionId,
                replacementVersionId,
                detailSuccess(replacementVersionId),
                emptyList(),
                versionHistory(currentVersionId = replacementVersionId, versions = listOf(versionId)),
            ),
        )
        // A null detail is a failure.
        assertFalse(
            routeReplacementReadbackVerified(transactionId, replacementVersionId, null, emptyList(), versionHistory()),
        )
    }

    // ---- copy ----

    @Test
    fun theFixedLegLineNamesTheObservedSideAndItsExactAmount() {
        val names = mapOf(observedAccount to "零钱")
        val nameOf: (AccountId) -> String = { names[it] ?: it.value }
        assertEquals("固定转出：零钱 · 100.00 CNY", routeReplacementFixedLegText(transferOut(), nameOf))
        assertEquals("固定转入：零钱 · 100.00 CNY", routeReplacementFixedLegText(transferIn(), nameOf))
        assertEquals("固定到账：零钱 · 100.00 CNY", routeReplacementFixedLegText(linkedRefund(), nameOf))
    }

    @Test
    fun theShapeTitleAndNoticeAndCheckCopyAreTheFrozenLiterals() {
        assertEquals(ROUTE_REPLACEMENT_TRANSFER_TITLE, routeReplacementOfferTitle(transferOut()))
        assertEquals(ROUTE_REPLACEMENT_LINKED_REFUND_TITLE, routeReplacementOfferTitle(linkedRefund()))
        assertNull(routeReplacementNoticeText(null))
        assertEquals(
            "替换未通过：SPINE_ROUTE_REPLACEMENT_TARGET_INVALID",
            routeReplacementNoticeText(RouteReplacementNotice.Rejected("SPINE_ROUTE_REPLACEMENT_TARGET_INVALID", null)),
        )
        assertEquals(
            ROUTE_REPLACEMENT_STALE_TEXT + "（SPINE_ROUTE_REPLACEMENT_STALE_CURRENT_VERSION）",
            routeReplacementNoticeText(RouteReplacementNotice.Stale("SPINE_ROUTE_REPLACEMENT_STALE_CURRENT_VERSION")),
        )
        assertEquals(ROUTE_REPLACEMENT_READBACK_FAILED_TEXT, routeReplacementNoticeText(RouteReplacementNotice.ReadbackFailed))
        assertEquals(ROUTE_REPLACEMENT_PREVIEW_UNAVAILABLE_TEXT, routeReplacementNoticeText(RouteReplacementNotice.PreviewUnavailable))
        assertEquals(ROUTE_REPLACEMENT_GRAPH_CHANGED_TEXT, routeReplacementNoticeText(RouteReplacementNotice.GraphChanged))
        assertNull(routeReplacementCheckText(RouteReplacementCheckOutcome.NONE))
        assertNotNull(routeReplacementCheckText(RouteReplacementCheckOutcome.ABSENT))
        assertNotNull(routeReplacementCheckText(RouteReplacementCheckOutcome.UNAVAILABLE))
    }

    @Test
    fun aNewTargetChoiceClearsEveryPreSubmitNoticeButNeverAPostSubmitState() {
        assertNull(RouteReplacementNotice.Rejected("X", null).clearedForNewChoice())
        assertNull(RouteReplacementNotice.Stale("X").clearedForNewChoice())
        assertNull(RouteReplacementNotice.PreviewUnavailable.clearedForNewChoice())
        assertEquals(RouteReplacementNotice.ReadbackFailed, RouteReplacementNotice.ReadbackFailed.clearedForNewChoice())
        assertEquals(RouteReplacementNotice.GraphChanged, RouteReplacementNotice.GraphChanged.clearedForNewChoice())
    }
}
