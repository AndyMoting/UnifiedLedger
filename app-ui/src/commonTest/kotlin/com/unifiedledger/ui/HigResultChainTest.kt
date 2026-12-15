package com.unifiedledger.ui

import com.unifiedledger.application.EntryType
import com.unifiedledger.application.ExpenseDraft
import com.unifiedledger.application.IncomeDraft
import com.unifiedledger.application.LedgerCurrentState
import com.unifiedledger.application.ParseManualExpenseAmount
import com.unifiedledger.application.TransferDraft
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.theme.UiDesignFamily
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * G2/G3/G4/G5 of the S4-1 result chain (D-S4-1-3/4/5; spec §12.1): the 「再记一笔」 state seam, the
 * completion leg, the `decide()` family split and the two-key availability projection.
 *
 * Everything here is a pure reducer/coordinator assertion — no composition, no device, no Gradle
 * harness. The three result objects stay field-less: the seam rides the EVENT, not the state.
 */
class HigResultChainTest {
    private val cny = CurrencyUnit("CNY", 2)
    private val reducer = P503ReducerImpl(ParseManualExpenseAmount(), cny)
    private val ledgerId = LedgerId("ledger-hig-result")
    private val current = LedgerCurrentState(ledgerId, transactions = emptyList(), balances = emptyList())
    private val accountId = AccountId("asset-payment-local")
    private val categoryId = CategoryId("expense-category-breakfast")
    private val occurredAt = Instant.parse("2026-01-15T00:30:00Z")
    private val results = listOf(P503AppState.Created, P503AppState.NoChange, P503AppState.Recovered)

    private fun intent(
        type: EntryType = EntryType.EXPENSE,
        originTab: P503Tab = P503Tab.HOME,
    ) = RetainedEntryIntent(
        type = type,
        amountText = "35.80",
        paymentAccountId = accountId,
        categoryId = categoryId,
        note = "lunch",
        occurredAt = occurredAt,
        originTab = originTab,
    )

    // ---- G2 / G4: the 「再记一笔」 seam (D-S4-1-3) ----

    @Test
    fun aRetainedIntentStartsTheSameTypeDraftFromEveryDeterminateResult() {
        results.forEach { result ->
            val editing =
                assertIs<P503AppState.Editing>(
                    reducer.reduce(result, P503UiEvent.SaveAndRecordAgain(intent = intent())),
                )
            val draft = assertIs<ExpenseDraft>(editing.draft)
            assertEquals(accountId, draft.paymentAccountId, "the same account as the retained intent")
            assertEquals(categoryId, draft.categoryId)
            // §12.1: the new draft starts EMPTY: the amount and the note never carry over.
            assertEquals("", draft.amountText)
            assertEquals("", draft.note)
            // A fresh request identity and no carried overview (the transient result carries none).
            assertNull(editing.requestId)
            assertNull(editing.overview)
            assertEquals(P503Tab.HOME, editing.originTab)
        }
    }

    @Test
    fun theRetainedTypeSelectsTheDraftSubtype() {
        val income =
            assertIs<P503AppState.Editing>(
                reducer.reduce(
                    P503AppState.Created,
                    P503UiEvent.SaveAndRecordAgain(intent = intent(type = EntryType.INCOME, originTab = P503Tab.ANALYSIS)),
                ),
            )
        assertIs<IncomeDraft>(income.draft)
        assertEquals(P503Tab.ANALYSIS, income.originTab, "the §12.1 key keeps the intent's origin tab")

        val transfer =
            assertIs<P503AppState.Editing>(
                reducer.reduce(
                    P503AppState.NoChange,
                    P503UiEvent.SaveAndRecordAgain(intent = intent(type = EntryType.TRANSFER)),
                ),
            )
        val transferDraft = assertIs<TransferDraft>(transfer.draft)
        assertEquals(accountId, transferDraft.sourceAccountId)
        // A transfer's destination and fee never carry over (E-1 migration table, T-4).
        assertNull(transferDraft.destinationAccountId)

        val refund =
            assertIs<P503AppState.Editing>(
                reducer.reduce(
                    P503AppState.Recovered,
                    P503UiEvent.SaveAndRecordAgain(intent = intent(type = EntryType.REFUND_RECEIPT)),
                ),
            )
        val refundDraft = assertIs<ExpenseDraft>(refund.draft)
        // V-18: a refund's re-record is an EMPTY expense draft — no inherited account or category.
        assertNull(refundDraft.paymentAccountId)
        assertNull(refundDraft.categoryId)
    }

    @Test
    fun aNullIntentKeepsTheFrozenAbsorption() {
        results.forEach { result ->
            assertSame(result, reducer.reduce(result, P503UiEvent.SaveAndRecordAgain()), "$result absorbs the legacy event")
            assertSame(
                result,
                reducer.reduce(result, P503UiEvent.SaveAndRecordAgain(revalidation = revalidation())),
                "the overview-shaped payload is still absorbed in a transient result",
            )
        }
    }

    @Test
    fun theOverviewAffordanceStillStartsTheEditorFromItsOwnOverview() {
        val overview =
            P503AppState.OverviewEmpty(state = current, selectedTab = P503Tab.HOME, retainedIntent = intent())
        val editing =
            assertIs<P503AppState.Editing>(
                reducer.reduce(overview, P503UiEvent.SaveAndRecordAgain(intent = null)),
            )
        // The P7-02 overview path is unchanged: its carried overview rides into the new editor.
        assertSame(current, editing.overview)
    }

    // ---- G4: the completion leg (D-S4-1-3) ----

    @Test
    fun theCompletionEventIsAbsorbedInEveryState() {
        val overview = P503AppState.OverviewEmpty(current)
        val editing = P503AppState.Editing(ExpenseDraft(accountId, categoryId, "35.80", occurredAt), null, current)
        (results + overview + editing).forEach { state ->
            assertSame(state, reducer.reduce(state, P503UiEvent.FinishResult), "$state absorbs the completion event")
        }
    }

    @Test
    fun theCompletionRefreshLandsTheHomeOverview() {
        results.forEach { result ->
            val landed =
                assertIs<P503AppState.OverviewEmpty>(
                    reducer.reduce(result, P503UiEvent.RefreshResult(current)),
                )
            assertEquals(P503Tab.HOME, landed.selectedTab)
            assertSame(current, landed.state)
        }
    }

    @Test
    fun aResultBornDraftReturnsToTheOverviewOnTheCompletionRefresh() {
        val editing =
            assertIs<P503AppState.Editing>(
                reducer.reduce(P503AppState.Created, P503UiEvent.SaveAndRecordAgain(intent = intent(originTab = P503Tab.ACCOUNTS))),
            )
        val landed = assertIs<P503AppState.OverviewEmpty>(reducer.reduce(editing, P503UiEvent.RefreshResult(current)))
        assertEquals(P503Tab.ACCOUNTS, landed.selectedTab, "the completion leg returns to the draft's origin tab")
        assertNull(landed.retainedIntent)
    }

    @Test
    fun anEditorWithACarriedOverviewStillAbsorbsTheRefresh() {
        val editing = P503AppState.Editing(ExpenseDraft(accountId, categoryId, "35.80", occurredAt), null, current)
        assertSame(editing, reducer.reduce(editing, P503UiEvent.RefreshResult(current)))
    }

    /**
     * r1 P1: the initial-load pair must stay the plain absorption it always was. It has no
     * `retainedIntent`/`pinnedTargets` members of its own, so folding it into the `RefreshResult` arm is
     * both a compile error and a widening of the change surface; this pins the split.
     */
    @Test
    fun theInitialLoadPairStaysAbsorbedOnAResultBornDraft() {
        val draft =
            assertIs<P503AppState.Editing>(
                reducer.reduce(P503AppState.Created, P503UiEvent.SaveAndRecordAgain(intent = intent())),
            )
        assertNull(draft.overview)
        assertSame(draft, reducer.reduce(draft, P503UiEvent.InitialLoadResult(current)))
        assertSame(draft, reducer.reduce(draft, P503UiEvent.InitialLoadFailed))
    }

    /**
     * r1 P2-1: a failed completion refresh keeps pointing at the same `Editing` instance (the reducer
     * absorbs `RefreshFailed`), so an instance-keyed served guard would turn the sheet's only close key
     * into a permanent no-op. The completion leg therefore always serves a draft; the host's refresh
     * single-flights, so an extra serve costs one coalesced re-read, never a write.
     */
    @Test
    fun aFailedCompletionRefreshStillServesTheDraftCloseAgain() {
        var refreshes = 0
        val coordinator = coordinator(UiDesignFamily.HIG) { refreshes += 1 }
        val draft =
            assertIs<P503AppState.Editing>(
                reducer.reduce(P503AppState.Created, P503UiEvent.SaveAndRecordAgain(intent = intent())),
            )
        // First close: served, and the authoritative read is issued.
        assertEquals(HostAction.RefreshAfterResult, coordinator.finishResult(draft))
        assertEquals(1, refreshes)
        // The read fails; the reducer absorbs the failure and the instance does not change.
        assertSame(draft, reducer.reduce(draft, P503UiEvent.RefreshFailed()))
        // Second close: still served. Without this the only visible close key would be dead forever.
        assertEquals(HostAction.RefreshAfterResult, coordinator.finishResult(draft))
        assertEquals(2, refreshes)
        // The RESULT objects keep their once-per-instance guard (a double-tap cannot double-read).
        assertEquals(HostAction.RefreshAfterResult, coordinator.finishResult(P503AppState.Created))
        assertEquals(3, refreshes)
        assertNull(coordinator.finishResult(P503AppState.Created))
        assertEquals(3, refreshes)
    }

    // ---- G3: the decide() family split (D-S4-1-4) ----

    @Test
    fun theHigFamilyDoesNotRefreshTheResultFaceAutomatically() {
        var refreshes = 0
        val coordinator = coordinator(UiDesignFamily.HIG) { refreshes += 1 }
        results.forEach { result ->
            assertNull(coordinator.decide(result), "$result stays on the HIG result face")
        }
        assertEquals(0, refreshes, "the result face is a destination, not a one-frame flash")
        // The completion leg then serves the SAME refresh exactly once.
        assertEquals(HostAction.RefreshAfterResult, coordinator.finishResult(P503AppState.Created))
        assertEquals(1, refreshes)
        assertNull(coordinator.finishResult(P503AppState.Created), "the served instance is guarded")
        assertEquals(1, refreshes)
    }

    @Test
    fun theP8FamilyKeepsTheFrozenAutomaticRefresh() {
        var refreshes = 0
        val coordinator = coordinator(UiDesignFamily.P8) { refreshes += 1 }
        assertEquals(HostAction.RefreshAfterResult, coordinator.decide(P503AppState.Created))
        assertEquals(1, refreshes)
        assertNull(coordinator.decide(P503AppState.Created), "the same instance is served once")
        assertEquals(1, refreshes)
        // The completion leg does not exist under P8 (its faces never dispatch the event).
        assertNull(coordinator.finishResult(P503AppState.NoChange))
        assertEquals(1, refreshes)
    }

    @Test
    fun theDefaultCoordinatorIsTheP8Family() {
        var refreshes = 0
        val coordinator =
            P503HostCoordinator(
                onRefresh = { refreshes += 1 },
                onSubmit = { _, _ -> },
                onCheck = { _, _ -> },
            )
        assertEquals(HostAction.RefreshAfterResult, coordinator.decide(P503AppState.Created))
        assertEquals(1, refreshes)
        assertNull(coordinator.finishResult(P503AppState.Created))
    }

    // ---- G4: the two-key projection (D-S4-1-5) ----

    @Test
    fun bothKeysExistWhenTheHostWiresBoth() {
        assertEquals(
            listOf(HigResultAction(label = HIG_RESULT_RECORD_AGAIN, primary = true), HigResultAction(label = HIG_RESULT_DONE, primary = false)),
            higResultActions(recordAgainAvailable = true, doneAvailable = true),
        )
    }

    @Test
    fun anUnwiredKeyIsAbsentRatherThanDead() {
        assertEquals(listOf(HigResultAction(label = HIG_RESULT_DONE, primary = false)), higResultActions(false, true))
        assertEquals(listOf(HigResultAction(label = HIG_RESULT_RECORD_AGAIN, primary = true)), higResultActions(true, false))
        assertTrue(higResultActions(false, false).isEmpty())
    }

    @Test
    fun theResultFaceAlwaysPaintsExactlyOnePrimaryKey() {
        // D-375：结果面只有一个主键。投影里标了 primary 的那个就是主键；宿主只接了「完成」时投影里没有
        // 主键（两键的 P8 形状不变），渲染侧把唯一的那个键升成主键，页面不会出现「有键却没有主键」。
        val both = higResultActions(recordAgainAvailable = true, doneAvailable = true)
        assertEquals(0, higResultPrimaryIndex(both))
        assertEquals(HIG_RESULT_RECORD_AGAIN, both[higResultPrimaryIndex(both)].label)
        assertEquals(0, higResultPrimaryIndex(higResultActions(recordAgainAvailable = true, doneAvailable = false)))
        val doneOnly = higResultActions(recordAgainAvailable = false, doneAvailable = true)
        assertEquals(0, higResultPrimaryIndex(doneOnly))
        assertEquals(HIG_RESULT_DONE, doneOnly[higResultPrimaryIndex(doneOnly)].label)
        // 没有可画的键时，就没有主键。
        assertEquals(-1, higResultPrimaryIndex(emptyList()))
    }

    // ---- G5: the HIG faces reuse the P8 sentences verbatim (D-S4-1-2) ----

    @Test
    fun theHigResultMessagesAreTheP8Sentences() {
        assertEquals("支出已创建", higResultMessage(P503AppState.Created))
        assertEquals("支出无变化（已存在相同记录）", higResultMessage(P503AppState.NoChange))
        assertEquals("支出已恢复", higResultMessage(P503AppState.Recovered))
        assertNull(higResultMessage(P503AppState.OverviewEmpty(current)))
        assertEquals("正在提交…", HIG_SUBMITTING_TEXT)
        assertEquals("重新核对", HIG_UNKNOWN_COMMIT_RETRY)
    }

    @Test
    fun theHigUnknownCommitMessagesAreTheP8Sentences() {
        assertEquals("提交结果未知，正在核对中…", higUnknownCommitMessage(UnknownCommitCheckOutcome.NONE))
        assertEquals("提交结果未知：账本中未找到该提交的入库记录。", higUnknownCommitMessage(UnknownCommitCheckOutcome.ABSENT))
        assertEquals("提交结果未知：核对暂不可用（本地数据库读取失败）。", higUnknownCommitMessage(UnknownCommitCheckOutcome.UNAVAILABLE))
        assertEquals(3, UnknownCommitCheckOutcome.entries.size)
    }

    private fun revalidation() =
        RetainedIntentRevalidation(
            accountIds = setOf(accountId),
            expenseCategoryIds = setOf(categoryId),
            incomeCategoryIds = setOf(categoryId),
        )

    private fun coordinator(
        family: UiDesignFamily,
        onRefresh: () -> Unit,
    ) = P503HostCoordinator(
        onRefresh = onRefresh,
        onSubmit = { _, _ -> },
        onCheck = { _, _ -> },
        designFamily = { family },
    )
}
