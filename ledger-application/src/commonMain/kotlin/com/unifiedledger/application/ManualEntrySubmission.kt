package com.unifiedledger.application

import com.unifiedledger.domain.LedgerId

/**
 * P7-02 S-1: the shared UI consumes application types only, so one entry-type-tagged union
 * carries the per-type submission outcome through the same `SubmissionResult` event. The
 * per-type results keep their own frozen shapes; this union adds no behavior of its own.
 */
sealed interface ManualEntrySubmissionResult {
    data class Expense(
        val result: ManualExpenseSubmissionResult,
    ) : ManualEntrySubmissionResult

    data class Income(
        val result: ManualIncomeSubmissionResult,
    ) : ManualEntrySubmissionResult

    data class Transfer(
        val result: ManualTransferSubmissionResult,
    ) : ManualEntrySubmissionResult

    data class Lend(
        val result: ManualLendSubmissionResult,
    ) : ManualEntrySubmissionResult

    data class Collect(
        val result: ManualCollectSubmissionResult,
    ) : ManualEntrySubmissionResult

    /** P8-03 i2b (D-312; spec section 2.2): the refund-receipt member of the shared union. */
    data class RefundReceipt(
        val result: ManualRefundReceiptSubmissionResult,
    ) : ManualEntrySubmissionResult
}

/**
 * P7-02 S-1: the shared analogue of [ManualEntrySubmissionResult] for the unknown-commit status
 * check, so the existing `CommitStatusResolved` event stays type-tagged for every entry type.
 */
sealed interface ManualEntryCommitResolution {
    data class Expense(
        val resolution: ManualExpenseCommitResolution,
    ) : ManualEntryCommitResolution

    data class Income(
        val resolution: ManualIncomeCommitResolution,
    ) : ManualEntryCommitResolution

    data class Transfer(
        val resolution: ManualTransferCommitResolution,
    ) : ManualEntryCommitResolution

    data class Lend(
        val resolution: ManualLendingCommitResolution,
    ) : ManualEntryCommitResolution

    data class Collect(
        val resolution: ManualLendingCommitResolution,
    ) : ManualEntryCommitResolution

    /** P8-03 i2b (D-312; spec section 2.2): the refund-receipt member of the read-back union. */
    data class RefundReceipt(
        val resolution: ManualRefundReceiptCommitResolution,
    ) : ManualEntryCommitResolution
}

/**
 * P7-02 S-1: entry-type-tagged save input. The composition root builds the per-type input it
 * already knows how to build; the shared submission entry point dispatches on this union.
 */
sealed interface ManualEntrySaveInput {
    val ledgerId: LedgerId

    val requestId: RequestId

    val note: String

    data class Expense(
        val input: ManualExpenseSaveInput,
        val occurrenceClaim: RecurringBillOccurrenceClaimRef? = null,
    ) : ManualEntrySaveInput {
        override val ledgerId: LedgerId get() = input.ledgerId

        override val requestId: RequestId get() = input.requestId

        override val note: String get() = input.note
    }

    data class Income(
        val input: ManualIncomeSaveInput,
    ) : ManualEntrySaveInput {
        override val ledgerId: LedgerId get() = input.ledgerId

        override val requestId: RequestId get() = input.requestId

        override val note: String get() = input.note
    }

    data class Transfer(
        val input: ManualTransferSaveInput,
    ) : ManualEntrySaveInput {
        override val ledgerId: LedgerId get() = input.ledgerId

        override val requestId: RequestId get() = input.requestId

        override val note: String get() = input.note
    }

    data class Lend(
        val input: ManualLendSaveInput,
    ) : ManualEntrySaveInput {
        override val ledgerId: LedgerId get() = input.ledgerId

        override val requestId: RequestId get() = input.requestId

        override val note: String get() = input.note
    }

    data class Collect(
        val input: ManualCollectSaveInput,
    ) : ManualEntrySaveInput {
        override val ledgerId: LedgerId get() = input.ledgerId

        override val requestId: RequestId get() = input.requestId

        override val note: String get() = input.note
    }

    /**
     * P8-03 i2b (D-312; spec section 2.2). The refund request carries no note field at all (spec
     * section 2.4 inherits the category; the note is not part of the frozen fingerprint), so
     * [note] is the empty string — the shared note-length gate can therefore never fire for it.
     */
    data class RefundReceipt(
        val input: ManualRefundReceiptRequest,
    ) : ManualEntrySaveInput {
        override val ledgerId: LedgerId get() = input.ledgerId

        override val requestId: RequestId get() = input.requestId

        override val note: String get() = ""
    }
}

/**
 * P7-02.C per-behavior lending submission, so [ExecuteManualEntrySubmission] can dispatch a LEND
 * or COLLECT save input without eagerly constructing a submission it may not need.
 */
interface ManualLendingSubmission {
    fun submitLend(input: ManualLendSaveInput): ManualLendSubmissionResult

    fun submitCollect(input: ManualCollectSaveInput): ManualCollectSubmissionResult
}

class ExecuteLendingSubmission(
    private val submission: ExecuteManualLendingSubmission,
) : ManualLendingSubmission {
    override fun submitLend(input: ManualLendSaveInput): ManualLendSubmissionResult = submission.saveLend(input)

    override fun submitCollect(input: ManualCollectSaveInput): ManualCollectSubmissionResult = submission.saveCollect(input)
}

/**
 * P7-02 S-1/S-4 shared submission entry point. It enforces the note length limit once (typed
 * rejection with zero formal writes) and then delegates to the per-type submission with the
 * exact same tracker/port instances the composition root injected, so claim-first idempotency
 * and the D-119 exception recovery order are unchanged.
 */
class ExecuteManualEntrySubmission(
    private val expense: ExecuteManualExpenseSubmission,
    private val income: ExecuteManualIncomeSubmission,
    private val transfer: ExecuteManualTransferSubmission? = null,
    private val lending: ManualLendingSubmission? = null,
    // P8-03 i2b (D-312; spec section 2.2): the refund-receipt delegate. Null keeps the pre-P8-03
    // constructions (startup tests, legacy graphs) compiling; a missing delegate on a refund input
    // is a composition-root wiring bug and fails fast, exactly like the transfer/lending branches.
    private val refund: SubmitManualRefundReceipt? = null,
) {
    /**
     * P8-03 i2b (D-312; spec section 4): whether the refund delegate is wired. The composition
     * roots' readiness probe reads THIS, not a sibling facade field, so a root cannot render the
     * entry while the fold's delegate is missing (a submit would then fail fast).
     */
    val hasRefundDelegate: Boolean get() = refund != null

    fun submit(input: ManualEntrySaveInput): ManualEntrySubmissionResult {
        validateEntryNote(input.note)?.let { violation ->
            return when (input) {
                is ManualEntrySaveInput.Expense ->
                    ManualEntrySubmissionResult.Expense(
                        ManualExpenseSubmissionResult.Application(
                            ManualExpenseSaveResult.Executed(ConfirmedManualExpenseResult.Rejected(violation)),
                        ),
                    )

                is ManualEntrySaveInput.Income ->
                    ManualEntrySubmissionResult.Income(
                        ManualIncomeSubmissionResult.Application(
                            ManualIncomeSaveResult.Executed(ConfirmedManualIncomeResult.Rejected(violation)),
                        ),
                    )

                is ManualEntrySaveInput.Transfer ->
                    ManualEntrySubmissionResult.Transfer(
                        ManualTransferSubmissionResult.Application(
                            ManualTransferSaveResult.Executed(ConfirmedManualTransferResult.Rejected(violation)),
                        ),
                    )

                is ManualEntrySaveInput.Lend ->
                    ManualEntrySubmissionResult.Lend(
                        ManualLendSubmissionResult.Application(
                            ManualLendSaveResult.Executed(ConfirmedManualLendingResult.Rejected(violation)),
                        ),
                    )

                is ManualEntrySaveInput.Collect ->
                    ManualEntrySubmissionResult.Collect(
                        ManualCollectSubmissionResult.Application(
                            ManualCollectSaveResult.Executed(ConfirmedManualLendingResult.Rejected(violation)),
                        ),
                    )

                // P8-03 i2b (D-312): unreachable. `ManualEntrySaveInput.RefundReceipt.note` is
                // constantly empty, so the note-length gate above can never have fired for a refund;
                // the branch exists to keep the fold exhaustive.
                is ManualEntrySaveInput.RefundReceipt -> error("refund entry carries no note")
            }
        }
        return when (input) {
            is ManualEntrySaveInput.Expense -> ManualEntrySubmissionResult.Expense(expense.submit(input.input, input.occurrenceClaim))
            is ManualEntrySaveInput.Income -> ManualEntrySubmissionResult.Income(income.submit(input.input))
            is ManualEntrySaveInput.Transfer -> {
                // P702IMPL-06: a missing delegate is a composition-root wiring bug and must fail
                // fast; surfacing it as UnknownCommit would strand the user on a dead-end screen.
                val submission = transfer ?: error("transfer submission delegate is not wired")
                ManualEntrySubmissionResult.Transfer(submission.submit(input.input))
            }

            is ManualEntrySaveInput.Lend -> {
                val submission = lending ?: error("lending submission delegate is not wired")
                ManualEntrySubmissionResult.Lend(submission.submitLend(input.input))
            }

            is ManualEntrySaveInput.Collect -> {
                val submission = lending ?: error("lending submission delegate is not wired")
                ManualEntrySubmissionResult.Collect(submission.submitCollect(input.input))
            }

            is ManualEntrySaveInput.RefundReceipt -> {
                val submission = refund ?: error("refund submission delegate is not wired")
                ManualEntrySubmissionResult.RefundReceipt(submission.submit(input.input))
            }
        }
    }
}
