package com.unifiedledger.ui

import com.unifiedledger.application.RequestId
import com.unifiedledger.domain.AccountId
import com.unifiedledger.ui.shell.DarkCounterpartyCreateResult
import com.unifiedledger.ui.shell.DarkEntryController
import com.unifiedledger.ui.shell.DarkEntryFrozenUnknown
import com.unifiedledger.ui.shell.DarkEntryKind
import com.unifiedledger.ui.shell.DarkEntryOptionsResult
import com.unifiedledger.ui.shell.DarkEntryRecheckOutcome
import com.unifiedledger.ui.shell.DarkEntryRecheckResult
import com.unifiedledger.ui.shell.DarkEntrySubmitOutcome
import com.unifiedledger.ui.shell.DarkEntrySubmitRequest
import com.unifiedledger.ui.shell.DarkEntrySubmitResult
import com.unifiedledger.ui.shell.DarkExpressionDraft
import com.unifiedledger.ui.shell.UNKNOWN_COMMIT_MESSAGE
import com.unifiedledger.ui.shell.darkQuickEntryHasUnsavedInput
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class DarkLendingSubmissionTest {
    @Test
    fun lendSubmitBuildsExactRequestWithAssociationAndPrefills() =
        runBlocking<Unit> {
            val gateway = DarkEntryFakeGateway(darkEntryOptions())
            val controller = DarkEntryController(gateway)
            controller.load()
            val outcome =
                controller.submit(
                    kind = DarkEntryKind.LEND,
                    draft = DarkExpressionDraft("100.50"),
                    categoryId = null,
                    accountId = darkEntryAccountId,
                    note = "借出",
                    counterpartyId = darkEntryCounterpartyId,
                    arrivedAt = darkEntryArrivedAt,
                    tagIds = setOf(darkEntryTagId),
                    merchantId = darkEntryMerchantId,
                )
            assertEquals(DarkEntrySubmitOutcome.Success, outcome)
            val request = assertIs<DarkEntrySubmitRequest.Lend>(gateway.requests.single())
            assertEquals(10_050L, request.amount.minorUnits)
            assertEquals(darkEntryCounterpartyId, request.counterpartyId)
            assertEquals(darkEntryAccountId, request.fundingAccountId)
            assertEquals("借出", request.note)
            assertEquals(setOf(darkEntryTagId), request.tagIds)
            assertEquals(darkEntryMerchantId, request.merchantId)
            assertEquals(darkEntryArrivedAt, request.occurredAt)

            val missingCounterparty =
                controller.submit(
                    kind = DarkEntryKind.LEND,
                    draft = DarkExpressionDraft("1.00"),
                    categoryId = null,
                    accountId = darkEntryAccountId,
                )
            assertTrue(assertIs<DarkEntrySubmitOutcome.Rejected>(missingCounterparty).message.contains("往来对象"))

            val badAccount =
                controller.submit(
                    kind = DarkEntryKind.LEND,
                    draft = DarkExpressionDraft("1.00"),
                    categoryId = null,
                    accountId = AccountId("foreign"),
                    counterpartyId = darkEntryCounterpartyId,
                )
            assertTrue(assertIs<DarkEntrySubmitOutcome.Rejected>(badAccount).message.contains("资产账户"))
            assertEquals(1, gateway.requests.size)

            // Prefilled counterparty opens a Lend without re-selecting it.
            val prefilledController =
                DarkEntryController(
                    gateway = gateway,
                    prefillCounterpartyId = darkEntryCounterpartyId,
                    prefillOriginalTransactionId = darkEntryOriginalId,
                )
            prefilledController.load()
            assertEquals(
                DarkEntrySubmitOutcome.Success,
                prefilledController.submit(
                    kind = DarkEntryKind.LEND,
                    draft = DarkExpressionDraft("2.00"),
                    categoryId = null,
                    accountId = darkEntryAccountId,
                ),
            )
            val prefilled = assertIs<DarkEntrySubmitRequest.Lend>(gateway.requests.last())
            assertEquals(darkEntryCounterpartyId, prefilled.counterpartyId)

            // Refund prefill works the same way.
            assertEquals(
                DarkEntrySubmitOutcome.Success,
                prefilledController.submit(
                    kind = DarkEntryKind.REFUND,
                    draft = DarkExpressionDraft("2.00"),
                    categoryId = null,
                    accountId = darkEntryAccountId,
                ),
            )
            val prefilledRefund = assertIs<DarkEntrySubmitRequest.Refund>(gateway.requests.last())
            assertEquals(darkEntryOriginalId, prefilledRefund.originalTransactionId)
        }

    @Test
    fun collectSubmitUsesExactInterestMinorUnitsAndRequiresCategory() =
        runBlocking<Unit> {
            val gateway = DarkEntryFakeGateway(darkEntryOptions())
            val controller = DarkEntryController(gateway)
            controller.load()

            val outcome =
                controller.submit(
                    kind = DarkEntryKind.COLLECT,
                    draft = DarkExpressionDraft("80.00"),
                    categoryId = null,
                    accountId = darkEntryAccountId,
                    note = "收回",
                    counterpartyId = darkEntryCounterpartyId,
                    interestDraft = DarkExpressionDraft("0.1+0.2"),
                    interestCategoryId = darkEntryInterestCategoryId,
                    arrivedAt = darkEntryArrivedAt,
                    tagIds = setOf(darkEntryTagId),
                    merchantId = darkEntryMerchantId,
                )
            assertEquals(DarkEntrySubmitOutcome.Success, outcome)
            val request = assertIs<DarkEntrySubmitRequest.Collect>(gateway.requests.single())
            assertEquals(8_000L, request.principal.minorUnits)
            assertEquals(30L, request.interest.minorUnits)
            assertEquals(darkEntryInterestCategoryId, request.interestCategoryId)
            assertEquals(darkEntryCounterpartyId, request.counterpartyId)
            assertEquals(darkEntryAccountId, request.destinationAccountId)
            assertEquals(setOf(darkEntryTagId), request.tagIds)
            assertEquals(darkEntryMerchantId, request.merchantId)

            // Blank interest is a genuine exact zero.
            controller.submit(
                kind = DarkEntryKind.COLLECT,
                draft = DarkExpressionDraft("1.00"),
                categoryId = null,
                accountId = darkEntryAccountId,
                counterpartyId = darkEntryCounterpartyId,
                interestDraft = DarkExpressionDraft(""),
                interestCategoryId = darkEntryInterestCategoryId,
            )
            assertEquals(0L, assertIs<DarkEntrySubmitRequest.Collect>(gateway.requests.last()).interest.minorUnits)

            val negativeInterest =
                controller.submit(
                    kind = DarkEntryKind.COLLECT,
                    draft = DarkExpressionDraft("1.00"),
                    categoryId = null,
                    accountId = darkEntryAccountId,
                    counterpartyId = darkEntryCounterpartyId,
                    interestDraft = DarkExpressionDraft("0-1"),
                    interestCategoryId = darkEntryInterestCategoryId,
                )
            assertTrue(assertIs<DarkEntrySubmitOutcome.Rejected>(negativeInterest).message.contains("负数"))
            assertEquals(2, gateway.requests.size)

            val missingCategory =
                controller.submit(
                    kind = DarkEntryKind.COLLECT,
                    draft = DarkExpressionDraft("1.00"),
                    categoryId = null,
                    accountId = darkEntryAccountId,
                    counterpartyId = darkEntryCounterpartyId,
                    interestDraft = DarkExpressionDraft("0"),
                    interestCategoryId = null,
                )
            assertTrue(assertIs<DarkEntrySubmitOutcome.Rejected>(missingCategory).message.contains("利息分类"))

            val wrongCategory =
                controller.submit(
                    kind = DarkEntryKind.COLLECT,
                    draft = DarkExpressionDraft("1.00"),
                    categoryId = null,
                    accountId = darkEntryAccountId,
                    counterpartyId = darkEntryCounterpartyId,
                    interestDraft = DarkExpressionDraft("0"),
                    interestCategoryId = darkEntryExpenseCategoryId,
                )
            assertTrue(assertIs<DarkEntrySubmitOutcome.Rejected>(wrongCategory).message.contains("有效"))
            assertEquals(2, gateway.requests.size)
        }

    @Test
    fun lendCancellationPropagatesAndUnavailableOptionsKeepState() =
        runBlocking<Unit> {
            val gateway = DarkEntryFakeGateway(darkEntryOptions())
            val controller = DarkEntryController(gateway)
            gateway.optionsResult =
                DarkEntryOptionsResult.Unavailable("暂时读不到")
            val loaded = controller.load()
            assertIs<DarkEntryOptionsResult.Unavailable>(loaded)
            assertEquals("暂时读不到", controller.loadError)
            assertNull(controller.options)

            gateway.optionsResult = null
            controller.load()
            val token = CancellationException("lend-cancel")
            gateway.submitCancellation = token
            val error =
                assertFailsWith<CancellationException> {
                    controller.submit(
                        kind = DarkEntryKind.LEND,
                        draft = DarkExpressionDraft("1.00"),
                        categoryId = null,
                        accountId = darkEntryAccountId,
                        counterpartyId = darkEntryCounterpartyId,
                    )
                }
            assertSame(token, error)
            assertTrue(!controller.submitting)
            assertEquals(0, gateway.requests.size)
        }

    @Test
    fun quickEntryUnsavedInputIncludesPendingCounterpartyName() {
        assertTrue(darkQuickEntryHasUnsavedInput(pendingCounterpartyName = "新往来"))
        assertFalse(darkQuickEntryHasUnsavedInput(pendingCounterpartyName = "   "))
        assertFalse(darkQuickEntryHasUnsavedInput())
    }

    @Test
    fun counterpartyCreationIsBlockedBySubmitRecheckUnknownAndCreationMutex() =
        runBlocking<Unit> {
            val submitGateway = DarkEntryFakeGateway(darkEntryOptions())
            submitGateway.submitGate = CompletableDeferred()
            val submitController = DarkEntryController(submitGateway)
            submitController.load()
            val submitJob =
                async(Dispatchers.Unconfined) {
                    submitController.submit(
                        kind = DarkEntryKind.EXPENSE,
                        draft = DarkExpressionDraft("1.00"),
                        categoryId = darkEntryExpenseCategoryId,
                        accountId = darkEntryAccountId,
                    )
                }
            while (!submitController.submitting) yield()
            val blockedDuringSubmit = submitController.createCounterparty("新往来")
            assertIs<DarkCounterpartyCreateResult.Failed>(blockedDuringSubmit)
            assertEquals(0, submitGateway.createCounterpartyCalls.size)
            submitGateway.submitGate?.complete(Unit)
            assertEquals(DarkEntrySubmitOutcome.Success, submitJob.await())

            val recheckGateway = DarkEntryFakeGateway(darkEntryOptions())
            recheckGateway.submitResult =
                DarkEntrySubmitResult.UnknownCommit(
                    UNKNOWN_COMMIT_MESSAGE,
                    DarkEntryFrozenUnknown.Refund(RequestId("req-block"), "sha256:fp"),
                )
            val recheckController = DarkEntryController(recheckGateway)
            recheckController.load()
            darkRefundSubmit(recheckController)
            val blockedByUnknown = recheckController.createCounterparty("新往来")
            assertIs<DarkCounterpartyCreateResult.Failed>(blockedByUnknown)
            recheckGateway.refundRecheckGate = CompletableDeferred()
            recheckGateway.refundRecheckResult = DarkEntryRecheckResult.Confirmed
            val recheckJob = async(Dispatchers.Unconfined) { recheckController.recheckUnknown() }
            while (!recheckController.rechecking) yield()
            val blockedByRecheck = recheckController.createCounterparty("另一个")
            assertIs<DarkCounterpartyCreateResult.Failed>(blockedByRecheck)
            assertEquals(0, recheckGateway.createCounterpartyCalls.size)
            recheckGateway.refundRecheckGate?.complete(Unit)
            assertEquals(DarkEntryRecheckOutcome.Confirmed, recheckJob.await())

            val createGateway = DarkEntryFakeGateway(darkEntryOptions())
            createGateway.createGate = CompletableDeferred()
            val createController = DarkEntryController(createGateway)
            createController.load()
            val createJob = async(Dispatchers.Unconfined) { createController.createCounterparty("新往来") }
            while (!createController.creatingCounterparty) yield()
            assertEquals(
                DarkEntrySubmitOutcome.Busy,
                createController.submit(
                    kind = DarkEntryKind.EXPENSE,
                    draft = DarkExpressionDraft("1.00"),
                    categoryId = darkEntryExpenseCategoryId,
                    accountId = darkEntryAccountId,
                ),
            )
            assertIs<DarkCounterpartyCreateResult.Failed>(createController.createCounterparty("第二个"))
            createGateway.createGate?.complete(Unit)
            assertIs<DarkCounterpartyCreateResult.Created>(createJob.await())
        }

    @Test
    fun onBusyChangedReportsTransitionsSynchronouslyAcrossSubmitRecheckAndFrozen() =
        runBlocking<Unit> {
            val events = mutableListOf<Boolean>()
            val gateway = DarkEntryFakeGateway(darkEntryOptions())
            gateway.submitGate = CompletableDeferred()
            val controller = DarkEntryController(gateway, onBusyChanged = { busy -> events += busy })
            controller.load()
            assertFalse(events.last())

            val submitJob =
                async(Dispatchers.Unconfined) {
                    controller.submit(
                        kind = DarkEntryKind.EXPENSE,
                        draft = DarkExpressionDraft("1.00"),
                        categoryId = darkEntryExpenseCategoryId,
                        accountId = darkEntryAccountId,
                    )
                }
            while (!controller.submitting) yield()
            assertTrue(events.last())
            gateway.submitGate?.complete(Unit)
            submitJob.await()
            assertFalse(events.last())

            gateway.submitGate = null
            gateway.submitResult =
                DarkEntrySubmitResult.UnknownCommit(
                    UNKNOWN_COMMIT_MESSAGE,
                    DarkEntryFrozenUnknown.Refund(RequestId("req-busy"), "sha256:fp"),
                )
            darkRefundSubmit(controller)
            assertTrue(controller.hasUnknownCommit)
            assertTrue(events.last())
            gateway.submitResult = DarkEntrySubmitResult.Success
            gateway.refundRecheckResult = DarkEntryRecheckResult.Confirmed
            controller.recheckUnknown()
            assertFalse(events.last())
        }
}
