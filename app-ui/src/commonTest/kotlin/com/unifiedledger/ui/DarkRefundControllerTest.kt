package com.unifiedledger.ui

import com.unifiedledger.application.ManualRefundCandidatesResult
import com.unifiedledger.application.RequestId
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CounterpartyId
import com.unifiedledger.ui.shell.DarkCounterpartyCreateResult
import com.unifiedledger.ui.shell.DarkEntryController
import com.unifiedledger.ui.shell.DarkEntryFrozenUnknown
import com.unifiedledger.ui.shell.DarkEntryKind
import com.unifiedledger.ui.shell.DarkEntryOptionsResult
import com.unifiedledger.ui.shell.DarkEntrySubmitOutcome
import com.unifiedledger.ui.shell.DarkEntrySubmitRequest
import com.unifiedledger.ui.shell.DarkEntrySubmitResult
import com.unifiedledger.ui.shell.DarkExpressionDraft
import com.unifiedledger.ui.shell.UNKNOWN_COMMIT_MESSAGE
import com.unifiedledger.ui.shell.capDarkEntryNote
import com.unifiedledger.ui.shell.darkCodePointCount
import com.unifiedledger.ui.shell.darkQuickEntryAvailableKinds
import com.unifiedledger.ui.shell.darkQuickEntryClearTypeScopedFields
import com.unifiedledger.ui.shell.darkQuickEntryLendingAccounts
import com.unifiedledger.ui.shell.darkQuickEntryRevalidateSelection
import com.unifiedledger.ui.shell.darkRefundRemainingCaption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class DarkRefundControllerTest {
    @Test
    fun availableKindsAndRevalidationFollowWiringAndLendingAccounts() {
        assertEquals(
            listOf(
                DarkEntryKind.EXPENSE,
                DarkEntryKind.INCOME,
                DarkEntryKind.TRANSFER,
                DarkEntryKind.LEND,
                DarkEntryKind.COLLECT,
                DarkEntryKind.REFUND,
            ),
            darkQuickEntryAvailableKinds(darkEntryOptions()),
        )
        assertEquals(
            listOf(DarkEntryKind.EXPENSE, DarkEntryKind.INCOME, DarkEntryKind.TRANSFER),
            darkQuickEntryAvailableKinds(darkEntryOptions().copy(refundAvailable = false, lendingAvailable = false)),
        )
        assertEquals(darkEntryOptions().lendingAccounts, darkQuickEntryLendingAccounts(darkEntryOptions()))
        val selection =
            darkQuickEntryRevalidateSelection(
                options = darkEntryOptions(),
                kind = DarkEntryKind.LEND,
                selectedCategoryId = darkEntryExpenseCategoryId.value,
                sourceAccountId = darkEntryAccount2.value,
                destinationAccountId = null,
            )
        assertNull(selection.categoryId)
        assertEquals(darkEntryAccount2.value, selection.sourceAccountId)
    }

    @Test
    fun refundSubmitUsesExactMinorUnitsHidesNoteAndEnforcesRemainingCapacity() =
        runBlocking<Unit> {
            val gateway = DarkEntryFakeGateway(darkEntryOptions())
            val controller = DarkEntryController(gateway)
            assertIs<DarkEntryOptionsResult.Loaded>(controller.load())

            val accepted =
                controller.submit(
                    kind = DarkEntryKind.REFUND,
                    draft = DarkExpressionDraft("12.34"),
                    categoryId = null,
                    accountId = darkEntryAccountId,
                    note = "退款不应带备注",
                    originalTransactionId = darkEntryOriginalId,
                    arrivedAt = darkEntryArrivedAt,
                    refundRemainingMinorUnits = 1_234L,
                )
            assertEquals(DarkEntrySubmitOutcome.Success, accepted)
            val request = assertIs<DarkEntrySubmitRequest.Refund>(gateway.requests.single())
            assertEquals(1_234L, request.amount.minorUnits)
            assertEquals(darkEntryCny, request.amount.currency)
            assertEquals(darkEntryOriginalId, request.originalTransactionId)
            assertEquals(darkEntryAccountId, request.destinationAccountId)
            assertEquals(darkEntryArrivedAt, request.arrivedAt)
            assertEquals("", request.note)

            val overCapacity =
                controller.submit(
                    kind = DarkEntryKind.REFUND,
                    draft = DarkExpressionDraft("12.35"),
                    categoryId = null,
                    accountId = darkEntryAccountId,
                    originalTransactionId = darkEntryOriginalId,
                    refundRemainingMinorUnits = 1_234L,
                )
            assertTrue(assertIs<DarkEntrySubmitOutcome.Rejected>(overCapacity).message.contains("剩余可退"))
            assertEquals(1, gateway.requests.size)

            val exhausted =
                controller.submit(
                    kind = DarkEntryKind.REFUND,
                    draft = DarkExpressionDraft("0.01"),
                    categoryId = null,
                    accountId = darkEntryAccountId,
                    originalTransactionId = darkEntryOriginalId,
                    refundRemainingMinorUnits = 0L,
                )
            assertTrue(assertIs<DarkEntrySubmitOutcome.Rejected>(exhausted).message.contains("无可退"))
            assertEquals(1, gateway.requests.size)
        }

    @Test
    fun refundSubmitRequiresOriginalDestinationAndAvailabilityAndExactZeroRejected() =
        runBlocking<Unit> {
            val gateway = DarkEntryFakeGateway(darkEntryOptions())
            val controller = DarkEntryController(gateway)
            controller.load()

            val missingOriginal =
                controller.submit(
                    kind = DarkEntryKind.REFUND,
                    draft = DarkExpressionDraft("1.00"),
                    categoryId = null,
                    accountId = darkEntryAccountId,
                )
            assertTrue(assertIs<DarkEntrySubmitOutcome.Rejected>(missingOriginal).message.contains("支出"))

            val missingDestination =
                controller.submit(
                    kind = DarkEntryKind.REFUND,
                    draft = DarkExpressionDraft("1.00"),
                    categoryId = null,
                    accountId = null,
                    originalTransactionId = darkEntryOriginalId,
                )
            assertTrue(assertIs<DarkEntrySubmitOutcome.Rejected>(missingDestination).message.contains("到账账户"))

            val zero =
                controller.submit(
                    kind = DarkEntryKind.REFUND,
                    draft = DarkExpressionDraft("0"),
                    categoryId = null,
                    accountId = darkEntryAccountId,
                    originalTransactionId = darkEntryOriginalId,
                )
            assertTrue(assertIs<DarkEntrySubmitOutcome.Rejected>(zero).message.contains("大于 0"))

            val ineligibleAccount =
                controller.submit(
                    kind = DarkEntryKind.REFUND,
                    draft = DarkExpressionDraft("1.00"),
                    categoryId = null,
                    accountId = AccountId("foreign"),
                    originalTransactionId = darkEntryOriginalId,
                )
            assertTrue(assertIs<DarkEntrySubmitOutcome.Rejected>(ineligibleAccount).message.contains("有效到账账户"))
            assertEquals(0, gateway.requests.size)

            gateway.options = darkEntryOptions().copy(refundAvailable = false)
            controller.load()
            val unavailable =
                controller.submit(
                    kind = DarkEntryKind.REFUND,
                    draft = DarkExpressionDraft("1.00"),
                    categoryId = null,
                    accountId = darkEntryAccountId,
                    originalTransactionId = darkEntryOriginalId,
                )
            assertTrue(assertIs<DarkEntrySubmitOutcome.Rejected>(unavailable).message.contains("退款"))
            assertEquals(0, gateway.requests.size)
        }

    @Test
    fun refundCandidatesPagingAndCounterpartyCreationDelegateWithCancellationPropagation() =
        runBlocking<Unit> {
            val gateway = DarkEntryFakeGateway(darkEntryOptions())
            val controller = DarkEntryController(gateway)
            val page = ManualRefundCandidatesResult.Loaded(listOf(darkRefundCandidate()), hasMore = true)
            gateway.refundCandidatesResult = page
            assertEquals(page, controller.loadRefundCandidates(pageSize = 5, pageOffset = 10))
            assertEquals(listOf(5 to 10), gateway.refundPageCalls)

            gateway.createCounterpartyResult =
                DarkCounterpartyCreateResult.Created(CounterpartyId("cp-9"), "新往来")
            val created = controller.createCounterparty("新往来")
            assertEquals(
                DarkCounterpartyCreateResult.Created(CounterpartyId("cp-9"), "新往来"),
                created,
            )
            assertEquals(listOf("新往来"), gateway.createCounterpartyCalls)

            gateway.refundCandidatesResult = ManualRefundCandidatesResult.Unavailable
            assertEquals(ManualRefundCandidatesResult.Unavailable, controller.loadRefundCandidates(3, 0))
            assertEquals(listOf(5 to 10, 3 to 0), gateway.refundPageCalls)

            val candidateToken = CancellationException("candidate-cancel")
            gateway.candidatesCancellation = candidateToken
            val candidateError = assertFailsWith<CancellationException> { controller.loadRefundCandidates(1, 0) }
            assertSame(candidateToken, candidateError)

            val createToken = CancellationException("create-cancel")
            gateway.createCancellation = createToken
            val createError = assertFailsWith<CancellationException> { controller.createCounterparty("x") }
            assertSame(createToken, createError)
        }

    @Test
    fun controllerRethrowsCancellationAndClearsBusyFlags() =
        runBlocking<Unit> {
            val gateway = DarkEntryFakeGateway(darkEntryOptions())
            val controller = DarkEntryController(gateway)

            val loadToken = CancellationException("load-cancel")
            gateway.loadCancellation = loadToken
            val loadError = assertFailsWith<CancellationException> { controller.load() }
            assertSame(loadToken, loadError)
            assertTrue(!controller.loading)

            gateway.loadCancellation = null
            controller.load()
            val submitToken = CancellationException("submit-cancel")
            gateway.submitCancellation = submitToken
            val submitError =
                assertFailsWith<CancellationException> {
                    controller.submit(
                        kind = DarkEntryKind.EXPENSE,
                        draft = DarkExpressionDraft("1.00"),
                        categoryId = darkEntryExpenseCategoryId,
                        accountId = darkEntryAccountId,
                    )
                }
            assertSame(submitToken, submitError)
            assertTrue(!controller.submitting)

            val recheckToken = CancellationException("recheck-cancel")
            gateway.submitCancellation = null
            gateway.submitResult =
                DarkEntrySubmitResult.UnknownCommit(
                    UNKNOWN_COMMIT_MESSAGE,
                    DarkEntryFrozenUnknown.Refund(RequestId("req-c"), "sha256:fp"),
                )
            controller.submit(
                kind = DarkEntryKind.REFUND,
                draft = DarkExpressionDraft("1.00"),
                categoryId = null,
                accountId = darkEntryAccountId,
                originalTransactionId = darkEntryOriginalId,
            )
            gateway.recheckCancellation = recheckToken
            val recheckError = assertFailsWith<CancellationException> { controller.recheckUnknown() }
            assertSame(recheckToken, recheckError)
            assertTrue(!controller.rechecking)
            assertIs<DarkEntryFrozenUnknown.Refund>(controller.frozenUnknown)
        }

    @Test
    fun noteCappingCountsUnicodeCodePointsWithoutSplittingEmoji() {
        val emoji = "\uD83D\uDE00"
        val capped = capDarkEntryNote(emoji.repeat(250))
        assertEquals(200, darkCodePointCount(capped))
        assertEquals(400, capped.length)
        assertEquals(emoji.repeat(200), capped)

        val mixed = capDarkEntryNote("a" + emoji.repeat(250))
        assertEquals(200, darkCodePointCount(mixed))
        assertEquals("a" + emoji.repeat(199), mixed)
        assertEquals("短备注", capDarkEntryNote("短备注"))
    }

    @Test
    fun refundRemainingCaptionMasksWhenAmountMaskingIsEnabled() {
        val candidate = darkRefundCandidate(remainingMinor = 8_000L)
        assertEquals("剩余可退 ¥80.00", darkRefundRemainingCaption(candidate, masked = false))
        val masked = darkRefundRemainingCaption(candidate, masked = true)
        assertEquals("剩余可退 ¥••••", masked)
        assertFalse(masked.contains("80"))
        assertEquals("请选择原支出", darkRefundRemainingCaption(null, masked = true))
    }

    @Test
    fun switchingTypeClearsTypeScopedFieldsAndConsumesOneShotPrefills() =
        runBlocking<Unit> {
            val cleared =
                darkQuickEntryClearTypeScopedFields(
                    previousKind = DarkEntryKind.LEND,
                    nextKind = DarkEntryKind.EXPENSE,
                    selectedCounterpartyId = darkEntryCounterpartyId.value,
                    selectedOriginalTransactionId = darkEntryOriginalId.value,
                    destinationAccountId = darkEntryAccount2.value,
                    selectedInterestCategoryId = darkEntryInterestCategoryId.value,
                    interestText = "1.00",
                )
            assertNull(cleared.selectedCounterpartyId)
            assertEquals(darkEntryOriginalId.value, cleared.selectedOriginalTransactionId)
            assertEquals(darkEntryAccount2.value, cleared.destinationAccountId)

            val fromRefund =
                darkQuickEntryClearTypeScopedFields(
                    previousKind = DarkEntryKind.REFUND,
                    nextKind = DarkEntryKind.EXPENSE,
                    selectedCounterpartyId = null,
                    selectedOriginalTransactionId = darkEntryOriginalId.value,
                    destinationAccountId = null,
                    selectedInterestCategoryId = null,
                    interestText = "",
                )
            assertNull(fromRefund.selectedOriginalTransactionId)

            val fromTransfer =
                darkQuickEntryClearTypeScopedFields(
                    previousKind = DarkEntryKind.TRANSFER,
                    nextKind = DarkEntryKind.EXPENSE,
                    selectedCounterpartyId = null,
                    selectedOriginalTransactionId = null,
                    destinationAccountId = darkEntryAccount2.value,
                    selectedInterestCategoryId = null,
                    interestText = "",
                )
            assertNull(fromTransfer.destinationAccountId)

            val fromCollect =
                darkQuickEntryClearTypeScopedFields(
                    previousKind = DarkEntryKind.COLLECT,
                    nextKind = DarkEntryKind.EXPENSE,
                    selectedCounterpartyId = darkEntryCounterpartyId.value,
                    selectedOriginalTransactionId = null,
                    destinationAccountId = null,
                    selectedInterestCategoryId = darkEntryInterestCategoryId.value,
                    interestText = "2.00",
                )
            assertNull(fromCollect.selectedCounterpartyId)
            assertNull(fromCollect.selectedInterestCategoryId)
            assertEquals("", fromCollect.interestText)

            // Switching back to lending does not resurrect the previous counterparty.
            val back =
                darkQuickEntryClearTypeScopedFields(
                    previousKind = DarkEntryKind.EXPENSE,
                    nextKind = DarkEntryKind.LEND,
                    selectedCounterpartyId = cleared.selectedCounterpartyId,
                    selectedOriginalTransactionId = cleared.selectedOriginalTransactionId,
                    destinationAccountId = cleared.destinationAccountId,
                    selectedInterestCategoryId = cleared.selectedInterestCategoryId,
                    interestText = cleared.interestText,
                )
            assertNull(back.selectedCounterpartyId)

            val gateway = DarkEntryFakeGateway(darkEntryOptions())
            val controller =
                DarkEntryController(
                    gateway = gateway,
                    prefillCounterpartyId = darkEntryCounterpartyId,
                    prefillOriginalTransactionId = darkEntryOriginalId,
                )
            controller.load()
            // The untouched prefill still works before any type switch.
            assertEquals(
                DarkEntrySubmitOutcome.Success,
                controller.submit(
                    kind = DarkEntryKind.LEND,
                    draft = DarkExpressionDraft("1.00"),
                    categoryId = null,
                    accountId = darkEntryAccountId,
                ),
            )
            controller.onEntryKindChanged(DarkEntryKind.LEND, DarkEntryKind.EXPENSE)
            val rejectedLend =
                controller.submit(
                    kind = DarkEntryKind.LEND,
                    draft = DarkExpressionDraft("1.00"),
                    categoryId = null,
                    accountId = darkEntryAccountId,
                )
            assertTrue(assertIs<DarkEntrySubmitOutcome.Rejected>(rejectedLend).message.contains("往来对象"))

            controller.onEntryKindChanged(DarkEntryKind.REFUND, DarkEntryKind.EXPENSE)
            val rejectedRefund =
                controller.submit(
                    kind = DarkEntryKind.REFUND,
                    draft = DarkExpressionDraft("1.00"),
                    categoryId = null,
                    accountId = darkEntryAccountId,
                )
            assertTrue(assertIs<DarkEntrySubmitOutcome.Rejected>(rejectedRefund).message.contains("支出"))
        }
}
