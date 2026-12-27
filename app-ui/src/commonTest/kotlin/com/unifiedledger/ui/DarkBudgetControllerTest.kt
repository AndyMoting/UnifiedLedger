package com.unifiedledger.ui

import com.unifiedledger.application.BUDGET_CONFIGURED_CURRENCY
import com.unifiedledger.application.BudgetAuthority
import com.unifiedledger.application.BudgetAuthorityReader
import com.unifiedledger.application.BudgetFailureCode
import com.unifiedledger.application.BudgetMonth
import com.unifiedledger.application.BudgetMonthResult
import com.unifiedledger.application.BudgetMonthView
import com.unifiedledger.application.BudgetTarget
import com.unifiedledger.application.P806Period
import com.unifiedledger.application.budgetMonthKey
import com.unifiedledger.application.budgetScopeKey
import com.unifiedledger.domain.BudgetId
import com.unifiedledger.domain.BudgetScope
import com.unifiedledger.domain.Category
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CategoryKind
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.shell.BudgetEditSource
import com.unifiedledger.ui.shell.BudgetEditTarget
import com.unifiedledger.ui.shell.DARK_BUDGET_CONFLICT_REFRESHING_MESSAGE
import com.unifiedledger.ui.shell.DARK_BUDGET_FROZEN_RECONCILED_MESSAGE
import com.unifiedledger.ui.shell.DARK_BUDGET_GENERATION_CHANGED_MESSAGE
import com.unifiedledger.ui.shell.DARK_BUDGET_INACTIVE_CATEGORY_MESSAGE
import com.unifiedledger.ui.shell.DARK_BUDGET_SAVED_READBACK_FAILED_MESSAGE
import com.unifiedledger.ui.shell.DARK_BUDGET_SUBMISSION_FROZEN_MESSAGE
import com.unifiedledger.ui.shell.DARK_BUDGET_WRITE_UNKNOWN_MESSAGE
import com.unifiedledger.ui.shell.DarkBudgetCategoryChoice
import com.unifiedledger.ui.shell.DarkBudgetConfigState
import com.unifiedledger.ui.shell.DarkBudgetController
import com.unifiedledger.ui.shell.DarkBudgetEditorEntry
import com.unifiedledger.ui.shell.DarkBudgetEditorState
import com.unifiedledger.ui.shell.DarkBudgetEditorStateResult
import com.unifiedledger.ui.shell.DarkBudgetUnknownFreezeHolder
import com.unifiedledger.ui.shell.DarkBudgetWriteResult
import com.unifiedledger.ui.shell.DarkInsightsGateway
import com.unifiedledger.ui.shell.DarkInsightsReadEnvelope
import com.unifiedledger.ui.shell.DarkInsightsReportResult
import com.unifiedledger.ui.shell.darkBudgetEditorStateFrom
import com.unifiedledger.ui.shell.darkBudgetLimitDraft
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkBudgetControllerTest {
    private val ledgerId = LedgerId("ledger-budget-controller")
    private val month = YearMonth(2026, 12)
    private val cny = CurrencyUnit("CNY", 2)
    private val foodId = CategoryId("cat-food")
    private val oldId = CategoryId("cat-old")
    private val incomeId = CategoryId("cat-salary")

    private data class SetCall(
        val month: YearMonth,
        val scope: BudgetScope,
        val limitMinorUnits: Long,
        val expectedRevision: Long,
    )

    private data class CloseCall(
        val month: YearMonth,
        val scope: BudgetScope,
        val expectedRevision: Long,
    )

    private class FakeBudgetGateway : DarkInsightsGateway {
        override var budgetAvailable: Boolean = true
        var editorHandler: suspend (YearMonth) -> DarkBudgetEditorStateResult = {
            DarkBudgetEditorStateResult.Unavailable("not configured")
        }
        var setHandler: suspend (YearMonth, BudgetScope, Long, Long) -> DarkBudgetWriteResult = { _, _, _, _ ->
            DarkBudgetWriteResult.Unavailable("not configured")
        }
        var closeHandler: suspend (YearMonth, BudgetScope, Long) -> DarkBudgetWriteResult = { _, _, _ ->
            DarkBudgetWriteResult.Unavailable("not configured")
        }
        var readGeneration: Int? = null
        var currentGeneration: Int? = null
        var cancelAfterSetDispatch = false
        var cancelAfterCloseDispatch = false
        val editorMonths = mutableListOf<YearMonth>()
        val setCalls = mutableListOf<SetCall>()
        val closeCalls = mutableListOf<CloseCall>()

        override val runtimeGeneration: Int? get() = currentGeneration

        override fun isCurrentGeneration(generation: Int?): Boolean = generation == null || currentGeneration == null || generation == currentGeneration

        override suspend fun loadReport(period: P806Period): DarkInsightsReportResult = DarkInsightsReportResult.Unavailable

        override suspend fun loadBudgetEditorState(month: YearMonth): DarkBudgetEditorStateResult {
            editorMonths += month
            return editorHandler(month)
        }

        override suspend fun loadBudgetEditorStateForLanding(month: YearMonth): DarkInsightsReadEnvelope<DarkBudgetEditorStateResult> =
            DarkInsightsReadEnvelope(
                generation = readGeneration ?: currentGeneration,
                value = loadBudgetEditorState(month),
            )

        override suspend fun loadBudgetEditorStateForLanding(target: BudgetEditTarget): DarkInsightsReadEnvelope<DarkBudgetEditorStateResult> =
            DarkInsightsReadEnvelope(
                generation = readGeneration ?: currentGeneration,
                value = loadBudgetEditorState(target.month),
            )

        override suspend fun setBudgetLimit(
            target: BudgetEditTarget,
            scope: BudgetScope,
            limitMinorUnits: Long,
            expectedRevision: Long,
        ): DarkBudgetWriteResult {
            setCalls += SetCall(target.month, scope, limitMinorUnits, expectedRevision)
            return setHandler(target.month, scope, limitMinorUnits, expectedRevision)
        }

        override suspend fun setBudgetLimitWithDispatch(
            target: BudgetEditTarget,
            scope: BudgetScope,
            limitMinorUnits: Long,
            expectedRevision: Long,
            onDispatchUncertain: () -> Unit,
        ): DarkBudgetWriteResult {
            setCalls += SetCall(target.month, scope, limitMinorUnits, expectedRevision)
            if (cancelAfterSetDispatch) {
                onDispatchUncertain()
                throw CancellationException("cancelled after dispatch")
            }
            return setHandler(target.month, scope, limitMinorUnits, expectedRevision)
        }

        override suspend fun closeBudget(
            target: BudgetEditTarget,
            scope: BudgetScope,
            expectedRevision: Long,
        ): DarkBudgetWriteResult {
            closeCalls += CloseCall(target.month, scope, expectedRevision)
            return closeHandler(target.month, scope, expectedRevision)
        }

        override suspend fun closeBudgetWithDispatch(
            target: BudgetEditTarget,
            scope: BudgetScope,
            expectedRevision: Long,
            onDispatchUncertain: () -> Unit,
        ): DarkBudgetWriteResult {
            closeCalls += CloseCall(target.month, scope, expectedRevision)
            if (cancelAfterCloseDispatch) {
                onDispatchUncertain()
                throw CancellationException("cancelled after close dispatch")
            }
            return closeHandler(target.month, scope, expectedRevision)
        }
    }

    private fun entry(
        scope: BudgetScope,
        label: String,
        state: DarkBudgetConfigState,
        revision: Long,
        categoryActive: Boolean = true,
        netExpenseMinorUnits: Long? = null,
    ): DarkBudgetEditorEntry =
        DarkBudgetEditorEntry(
            scope = scope,
            categoryId = (scope as? BudgetScope.Category)?.categoryId,
            label = label,
            categoryActive = categoryActive,
            state = state,
            revision = revision,
            netExpenseMinorUnits = netExpenseMinorUnits,
        )

    private fun editorState(
        totalState: DarkBudgetConfigState = DarkBudgetConfigState.Unconfigured,
        totalRevision: Long = 0L,
        categories: List<DarkBudgetEditorEntry> = emptyList(),
        addable: List<DarkBudgetCategoryChoice> = emptyList(),
    ): DarkBudgetEditorState =
        DarkBudgetEditorState(
            month = month,
            currency = cny,
            total =
                entry(
                    scope = BudgetScope.Total,
                    label = "总预算",
                    state = totalState,
                    revision = totalRevision,
                ),
            categories = categories,
            addableCategories = addable,
        )

    private fun authority(
        scope: BudgetScope,
        revision: Long,
        limitMinorUnits: Long?,
    ): BudgetAuthority =
        BudgetAuthority(
            budgetId = BudgetId("budget-${budgetScopeKey(scope)}"),
            target =
                BudgetTarget(
                    ledgerId = ledgerId,
                    monthKey = budgetMonthKey(month),
                    currency = BUDGET_CONFIGURED_CURRENCY,
                    scopeKey = budgetScopeKey(scope),
                    scopeCategoryId = (scope as? BudgetScope.Category)?.categoryId,
                ),
            revision = revision,
            limitMinorUnits = limitMinorUnits,
        )

    private fun catalog(): LedgerCatalog =
        (
            LedgerCatalog.create(
                accounts = emptyList(),
                categories =
                    listOf(
                        Category(
                            id = oldId,
                            ledgerId = ledgerId,
                            parentId = null,
                            postingAccountId = null,
                            active = false,
                            kind = CategoryKind.EXPENSE,
                            name = "旧分类",
                        ),
                        Category(
                            id = foodId,
                            ledgerId = ledgerId,
                            parentId = null,
                            postingAccountId = null,
                            active = true,
                            kind = CategoryKind.EXPENSE,
                            name = "餐饮",
                        ),
                        Category(
                            id = incomeId,
                            ledgerId = ledgerId,
                            parentId = null,
                            postingAccountId = null,
                            active = true,
                            kind = CategoryKind.INCOME,
                            name = "工资",
                        ),
                    ),
            ) as DomainResult.Success
        ).value

    @Test
    fun loadEmptyEditorIsUnconfiguredNotAnError() =
        runBlocking {
            val gateway = FakeBudgetGateway()
            gateway.editorHandler = { DarkBudgetEditorStateResult.Loaded(editorState()) }
            val controller = DarkBudgetController(gateway, month)

            controller.load()

            assertFalse(controller.loading)
            assertNull(controller.loadError)
            val state = assertNotNull(controller.state)
            assertTrue(state.isEmpty)
            assertTrue(state.total.isUnconfigured)
            assertEquals(0L, state.total.revision)
            assertTrue(state.categories.isEmpty())
            assertEquals(listOf(month), gateway.editorMonths)
        }

    @Test
    fun loadUnavailableFailsClosedWithoutState() =
        runBlocking {
            val gateway = FakeBudgetGateway()
            gateway.editorHandler = { DarkBudgetEditorStateResult.Unavailable("预算读取失败") }
            val controller = DarkBudgetController(gateway, month)

            controller.load()

            assertFalse(controller.loading)
            assertNull(controller.state)
            assertEquals("预算读取失败", controller.loadError)
        }

    @Test
    fun stateMappingDistinguishesUnconfiguredZeroAndClosed() {
        val view =
            BudgetMonthView(
                ledgerId = ledgerId,
                month = month,
                catalogVersion = 7L,
                total =
                    BudgetMonthResult.Success(
                        BudgetMonth(
                            ledgerId = ledgerId,
                            month = month,
                            currency = cny,
                            scope = BudgetScope.Total,
                            limitMinorUnits = 0L,
                            netExpenseMinorUnits = 123L,
                            remainingMinorUnits = -123L,
                            overspentMinorUnits = 0L,
                        ),
                    ),
                categories =
                    listOf(
                        BudgetMonthResult.Success(
                            BudgetMonth(
                                ledgerId = ledgerId,
                                month = month,
                                currency = cny,
                                scope = BudgetScope.Category(oldId),
                                limitMinorUnits = null,
                                netExpenseMinorUnits = 0L,
                                remainingMinorUnits = null,
                                overspentMinorUnits = null,
                            ),
                        ),
                    ),
            )
        val authorities =
            mapOf(
                budgetScopeKey(BudgetScope.Total) to authority(BudgetScope.Total, revision = 1L, limitMinorUnits = 0L),
                budgetScopeKey(BudgetScope.Category(oldId)) to
                    authority(BudgetScope.Category(oldId), revision = 2L, limitMinorUnits = null),
            )
        val state =
            assertNotNull(
                darkBudgetEditorStateFrom(
                    ledgerId = ledgerId,
                    month = month,
                    view = view,
                    catalog = catalog(),
                    authorityReader = BudgetAuthorityReader { target -> authorities[target.scopeKey] },
                ),
            )
        assertTrue(state.total.isMonitored)
        assertEquals(0L, state.total.limitMinorUnits)
        assertEquals(1L, state.total.revision)
        assertEquals(123L, state.total.netExpenseMinorUnits)
        val oldEntry = state.categories.single()
        assertTrue(oldEntry.isClosed)
        assertNull(oldEntry.limitMinorUnits)
        assertEquals(2L, oldEntry.revision)
        assertFalse(oldEntry.categoryActive)
        assertEquals(listOf(foodId), state.addableCategories.map { choice -> choice.categoryId })
        assertEquals(0L, state.addableCategories.single().expectedRevision)
        assertFalse(state.isEmpty)
    }

    @Test
    fun exactLimitDraftParsesExactMinorUnitsAndRejectsNegativeOrOverPrecision() {
        assertEquals(BudgetLimitDraft.Valid(5_000L), darkBudgetLimitDraft("50", cny))
        assertEquals(BudgetLimitDraft.Valid(5_050L), darkBudgetLimitDraft("50.5", cny))
        assertEquals(BudgetLimitDraft.Valid(5_055L), darkBudgetLimitDraft("50.55", cny))
        assertEquals(BudgetLimitDraft.Valid(0L), darkBudgetLimitDraft("0", cny))
        assertEquals(BudgetLimitDraft.Valid(0L), darkBudgetLimitDraft("0.00", cny))
        assertEquals(BudgetLimitDraft.Invalid, darkBudgetLimitDraft("-1", cny))
        assertEquals(BudgetLimitDraft.Invalid, darkBudgetLimitDraft("-0.01", cny))
        assertEquals(BudgetLimitDraft.Invalid, darkBudgetLimitDraft("50.555", cny))
        assertEquals(BudgetLimitDraft.Invalid, darkBudgetLimitDraft("50.500", cny))
        assertEquals(BudgetLimitDraft.Invalid, darkBudgetLimitDraft("050", cny))
        assertEquals(BudgetLimitDraft.Invalid, darkBudgetLimitDraft("abc", cny))
        assertEquals(BudgetLimitDraft.Invalid, darkBudgetLimitDraft("", cny))
        assertEquals(BudgetLimitDraft.Invalid, darkBudgetLimitDraft("1 0", cny))
        val zeroPrecision = CurrencyUnit("JPY", 0)
        assertEquals(BudgetLimitDraft.Valid(100L), darkBudgetLimitDraft("100", zeroPrecision))
        assertEquals(BudgetLimitDraft.Invalid, darkBudgetLimitDraft("100.0", zeroPrecision))
    }

    @Test
    fun casConflictReloadsAndRebasesTheEditorRevision() =
        runBlocking {
            val gateway = FakeBudgetGateway()
            val firstState =
                editorState(
                    totalState = DarkBudgetConfigState.Monitored(1_000L),
                    totalRevision = 1L,
                )
            val secondState =
                editorState(
                    totalState = DarkBudgetConfigState.Monitored(2_000L),
                    totalRevision = 2L,
                )
            var loadCount = 0
            gateway.editorHandler = {
                loadCount += 1
                DarkBudgetEditorStateResult.Loaded(if (loadCount == 1) firstState else secondState)
            }
            gateway.setHandler = { _, _, _, _ ->
                DarkBudgetWriteResult.Conflict(BudgetFailureCode.BUDGET_REVISION_CONFLICT)
            }
            var changedCount = 0
            val controller = DarkBudgetController(gateway, month) { changedCount += 1 }

            controller.load()
            assertTrue(controller.openEditor(assertNotNull(controller.state).total))
            controller.updateLimitText("12.34")
            val result = controller.saveLimit()

            assertIs<DarkBudgetWriteResult.Conflict>(result)
            assertEquals(
                listOf(SetCall(month, BudgetScope.Total, 1_234L, 1L)),
                gateway.setCalls,
            )
            assertEquals(2, loadCount)
            assertEquals(2L, assertNotNull(controller.state).total.revision)
            assertEquals(2L, assertNotNull(controller.editing).revision)
            assertTrue(assertNotNull(controller.notice).contains("预算刚被更新"))
            assertFalse(assertNotNull(controller.notice).contains("BudgetRevisionConflict"))
            assertTrue(controller.noticeIsError)
            assertEquals(0, changedCount)
        }

    @Test
    fun acceptedSaveAndCloseBumpCallbackAndReload() =
        runBlocking {
            val gateway = FakeBudgetGateway()
            var loadCount = 0
            gateway.editorHandler = {
                loadCount += 1
                val state =
                    when (loadCount) {
                        1 -> editorState(DarkBudgetConfigState.Monitored(0L), 1L)
                        2 -> editorState(DarkBudgetConfigState.Monitored(0L), 2L)
                        else -> editorState(DarkBudgetConfigState.Closed, 3L)
                    }
                DarkBudgetEditorStateResult.Loaded(state)
            }
            gateway.setHandler = { _, _, _, _ -> DarkBudgetWriteResult.Accepted(2L) }
            gateway.closeHandler = { _, _, _ -> DarkBudgetWriteResult.Accepted(3L) }
            var changedCount = 0
            val controller = DarkBudgetController(gateway, month) { changedCount += 1 }

            controller.load()
            assertTrue(controller.openEditor(assertNotNull(controller.state).total))
            controller.updateLimitText("0")
            val saved = controller.saveLimit()
            assertIs<DarkBudgetWriteResult.Accepted>(saved)
            assertEquals(1, changedCount)
            assertNull(controller.editing)
            assertEquals(2L, assertNotNull(controller.state).total.revision)

            assertTrue(controller.openEditor(assertNotNull(controller.state).total))
            val closed = controller.closeBudget()
            assertIs<DarkBudgetWriteResult.Accepted>(closed)
            assertEquals(2, changedCount)
            assertEquals(listOf(CloseCall(month, BudgetScope.Total, 2L)), gateway.closeCalls)
            assertTrue(assertNotNull(controller.state).total.isClosed)
        }

    @Test
    fun cancellationExceptionPropagatesFromLoadAndWrite() =
        runBlocking {
            val loadGateway = FakeBudgetGateway()
            loadGateway.editorHandler = { throw CancellationException("budget load cancelled") }
            val loadController = DarkBudgetController(loadGateway, month)
            assertFailsWith<CancellationException> { loadController.load() }
            assertFalse(loadController.loading)

            val writeGateway = FakeBudgetGateway()
            writeGateway.editorHandler = {
                DarkBudgetEditorStateResult.Loaded(
                    editorState(DarkBudgetConfigState.Monitored(100L), 1L),
                )
            }
            writeGateway.setHandler = { _, _, _, _ -> throw CancellationException("budget write cancelled") }
            val writeController = DarkBudgetController(writeGateway, month)
            writeController.load()
            assertTrue(writeController.openEditor(assertNotNull(writeController.state).total))
            writeController.updateLimitText("1.00")
            assertFailsWith<CancellationException> { writeController.saveLimit() }
            assertFalse(writeController.submitting)
            assertEquals(1, writeGateway.setCalls.size)
        }

    @Test
    fun staleLoadResultDoesNotOverwriteTheNewerEditorState() =
        runBlocking {
            val first = CompletableDeferred<DarkBudgetEditorStateResult>()
            val second = CompletableDeferred<DarkBudgetEditorStateResult>()
            val gateway = FakeBudgetGateway()
            var calls = 0
            gateway.editorHandler = {
                if (calls == 0) {
                    calls += 1
                    first.await()
                } else {
                    calls += 1
                    second.await()
                }
            }
            val controller = DarkBudgetController(gateway, month)
            val scope = CoroutineScope(Dispatchers.Unconfined)
            val stateA = editorState(DarkBudgetConfigState.Monitored(100L), 1L)
            val stateB = editorState(DarkBudgetConfigState.Closed, 2L)

            val firstLoad = scope.async { controller.load() }
            val secondLoad = scope.async { controller.load() }
            second.complete(DarkBudgetEditorStateResult.Loaded(stateB))
            secondLoad.await()
            assertEquals(stateB, controller.state)
            assertFalse(controller.loading)

            first.complete(DarkBudgetEditorStateResult.Loaded(stateA))
            firstLoad.await()
            assertEquals(stateB, controller.state)
            assertFalse(controller.loading)
            assertEquals(listOf(month, month), gateway.editorMonths)
            scope.cancel()
        }

    @Test
    fun inactiveCategoryExistingEntryCanBeEditedButNewBindingIsRejected() =
        runBlocking {
            val existing = entry(BudgetScope.Category(oldId), "旧分类", DarkBudgetConfigState.Monitored(100L), 2L, categoryActive = false)
            val newBinding = entry(BudgetScope.Category(oldId), "旧分类", DarkBudgetConfigState.Unconfigured, 0L, categoryActive = false)
            val gateway = FakeBudgetGateway()
            gateway.editorHandler = {
                DarkBudgetEditorStateResult.Loaded(
                    editorState(
                        totalState = DarkBudgetConfigState.Unconfigured,
                        categories = listOf(existing),
                    ),
                )
            }
            var changedCount = 0
            val controller = DarkBudgetController(gateway, month) { changedCount += 1 }

            controller.load()
            assertTrue(controller.canEdit(existing))
            assertTrue(controller.openEditor(existing))
            assertNotNull(controller.editing)
            controller.cancelEditor()

            assertFalse(controller.canEdit(newBinding))
            assertFalse(controller.openEditor(newBinding))
            assertNull(controller.editing)
            assertEquals(DARK_BUDGET_INACTIVE_CATEGORY_MESSAGE, controller.notice)
            assertTrue(controller.noticeIsError)

            controller.clearNotice()
            assertTrue(controller.openEditor(existing))
            controller.updateLimitText("2.00")
            gateway.setHandler = { _, _, _, _ -> DarkBudgetWriteResult.Accepted(3L) }
            val saved = controller.saveLimit()
            assertIs<DarkBudgetWriteResult.Accepted>(saved)
            assertEquals(1, changedCount)
        }

    @Test
    fun viewAndAuthorityDisagreementFailsClosed() {
        val view =
            BudgetMonthView(
                ledgerId = ledgerId,
                month = month,
                catalogVersion = 7L,
                total = null,
                categories =
                    listOf(
                        BudgetMonthResult.Success(
                            BudgetMonth(
                                ledgerId = ledgerId,
                                month = month,
                                currency = cny,
                                scope = BudgetScope.Category(oldId),
                                limitMinorUnits = 100L,
                                netExpenseMinorUnits = 0L,
                                remainingMinorUnits = 100L,
                                overspentMinorUnits = 0L,
                            ),
                        ),
                    ),
            )
        val result =
            darkBudgetEditorStateFrom(
                ledgerId = ledgerId,
                month = month,
                view = view,
                catalog = catalog(),
                authorityReader = BudgetAuthorityReader { null },
            )
        assertNull(result)
    }

    @Test
    fun closedTotalIsReconfiguredUsingItsCurrentAuthorityRevision() =
        runBlocking {
            val gateway = FakeBudgetGateway()
            gateway.editorHandler = {
                DarkBudgetEditorStateResult.Loaded(
                    editorState(
                        totalState = DarkBudgetConfigState.Closed,
                        totalRevision = 5L,
                    ),
                )
            }
            gateway.setHandler = { _, _, _, _ -> DarkBudgetWriteResult.Accepted(6L) }
            val controller = DarkBudgetController(gateway, month)

            controller.load()
            assertTrue(controller.openScope(BudgetScope.Total))
            controller.updateLimitText("10.00")
            val saved = controller.saveLimit()

            assertIs<DarkBudgetWriteResult.Accepted>(saved)
            assertEquals(
                listOf(SetCall(month, BudgetScope.Total, 1_000L, 5L)),
                gateway.setCalls,
            )
        }

    @Test
    fun conflictReloadKeepsUserInputAndRequiresAnExplicitSecondSave() =
        runBlocking {
            val gateway = FakeBudgetGateway()
            var loadCount = 0
            gateway.editorHandler = {
                loadCount += 1
                DarkBudgetEditorStateResult.Loaded(
                    editorState(
                        totalState = DarkBudgetConfigState.Monitored(if (loadCount == 1) 1_000L else 2_000L),
                        totalRevision = loadCount.toLong(),
                    ),
                )
            }
            gateway.setHandler = { _, _, limit, revision ->
                if (revision == 1L) {
                    DarkBudgetWriteResult.Conflict(BudgetFailureCode.BUDGET_REVISION_CONFLICT)
                } else {
                    DarkBudgetWriteResult.Accepted(3L)
                }
            }
            val controller = DarkBudgetController(gateway, month)
            controller.load()
            assertTrue(controller.openScope(BudgetScope.Total))
            controller.updateLimitText("12.34")

            assertIs<DarkBudgetWriteResult.Conflict>(controller.saveLimit())
            assertEquals("12.34", controller.limitText)
            assertEquals(2L, assertNotNull(controller.editing).revision)
            assertEquals(1, gateway.setCalls.size)
            assertTrue(controller.noticeIsError)

            assertIs<DarkBudgetWriteResult.Accepted>(controller.saveLimit())
            assertEquals(
                listOf(
                    SetCall(month, BudgetScope.Total, 1_234L, 1L),
                    SetCall(month, BudgetScope.Total, 1_234L, 2L),
                ),
                gateway.setCalls,
            )
        }

    @Test
    fun unknownResultFreezesThatTargetReloadsRevisionAndNeverClaimsSuccess() =
        runBlocking {
            val gateway = FakeBudgetGateway()
            var loadCount = 0
            gateway.editorHandler = {
                loadCount += 1
                DarkBudgetEditorStateResult.Loaded(
                    editorState(
                        totalState = DarkBudgetConfigState.Monitored(if (loadCount == 1) 1_000L else 1_000L),
                        totalRevision = loadCount.toLong(),
                    ),
                )
            }
            gateway.setHandler = { _, _, _, _ -> DarkBudgetWriteResult.Unknown("提交结果未确认，暂勿重复提交") }
            val controller = DarkBudgetController(gateway, month)
            controller.load()
            assertTrue(controller.openScope(BudgetScope.Total))
            controller.updateLimitText("10.00")

            val result = controller.saveLimit()

            assertIs<DarkBudgetWriteResult.Unknown>(result)
            assertEquals(1, gateway.setCalls.size)
            assertEquals(2, loadCount)
            assertEquals("10.00", controller.limitText)
            assertEquals(2L, assertNotNull(controller.editing).revision)
            assertTrue(controller.editingFrozen)
            assertFalse(controller.saveEnabled)
            assertFalse(controller.closeEnabled)
            assertTrue(controller.noticeIsError)
            assertTrue(controller.notice.orEmpty().contains("未确认"))
            assertFalse(controller.notice.orEmpty().contains("已保存"))

            assertNull(controller.saveLimit())
            assertEquals(1, gateway.setCalls.size)
        }

    @Test
    fun acceptedWriteWithFailedReadBackShowsDistinctNoticeAndAllowsRetryRead() =
        runBlocking {
            val gateway = FakeBudgetGateway()
            var loadCount = 0
            gateway.editorHandler = {
                loadCount += 1
                when (loadCount) {
                    1 -> DarkBudgetEditorStateResult.Loaded(editorState(DarkBudgetConfigState.Unconfigured, 0L))
                    2 -> DarkBudgetEditorStateResult.Unavailable("回读失败")
                    else -> DarkBudgetEditorStateResult.Loaded(editorState(DarkBudgetConfigState.Monitored(1_000L), 1L))
                }
            }
            gateway.setHandler = { _, _, _, _ -> DarkBudgetWriteResult.Accepted(1L) }
            var changedCount = 0
            val controller = DarkBudgetController(gateway, month) { changedCount += 1 }
            controller.load()
            assertTrue(controller.openScope(BudgetScope.Total))
            controller.updateLimitText("10.00")

            assertIs<DarkBudgetWriteResult.Accepted>(controller.saveLimit())
            assertEquals(1, changedCount)
            assertNull(controller.editing)
            assertNull(controller.state)
            assertEquals("回读失败", controller.loadError)
            assertEquals(DARK_BUDGET_SAVED_READBACK_FAILED_MESSAGE, controller.notice)
            assertTrue(controller.noticeIsError)

            controller.load()
            assertNull(controller.loadError)
            assertEquals(1_000L, assertNotNull(controller.state).total.limitMinorUnits)
            assertNull(controller.notice)
            assertFalse(controller.noticeIsError)
        }

    @Test
    fun preSubmitUnavailableDoesNotFreezeAndRapidSecondSubmitIsIgnored() =
        runBlocking {
            val gateway = FakeBudgetGateway()
            gateway.editorHandler = {
                DarkBudgetEditorStateResult.Loaded(editorState(DarkBudgetConfigState.Monitored(100L), 1L))
            }
            gateway.setHandler = { _, _, _, _ -> DarkBudgetWriteResult.Unavailable("提交前不可用") }
            val controller = DarkBudgetController(gateway, month)
            controller.load()
            assertTrue(controller.openScope(BudgetScope.Total))
            controller.updateLimitText("1.00")

            assertIs<DarkBudgetWriteResult.Unavailable>(controller.saveLimit())
            assertFalse(controller.editingFrozen)
            assertTrue(controller.saveEnabled)
            assertNotNull(controller.editing)

            val started = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<DarkBudgetWriteResult>()
            gateway.setHandler = { _, _, _, _ ->
                started.complete(Unit)
                gate.await()
            }
            controller.updateLimitText("2.00")
            val first = async(Dispatchers.Unconfined) { controller.saveLimit() }
            started.await()
            assertNull(controller.saveLimit())
            gate.complete(DarkBudgetWriteResult.Accepted(2L))
            assertIs<DarkBudgetWriteResult.Accepted>(first.await())
            assertEquals(2, gateway.setCalls.size)
        }

    @Test
    fun suspendedConflictReadbackBlocksSecondSaveAndCloseUntilAuthoritativeReload() =
        runBlocking {
            val gateway = FakeBudgetGateway()
            val firstState = editorState(DarkBudgetConfigState.Monitored(1_000L), 1L)
            val secondState = editorState(DarkBudgetConfigState.Monitored(2_000L), 2L)
            val readbackStarted = CompletableDeferred<Unit>()
            val readbackGate = CompletableDeferred<DarkBudgetEditorStateResult>()
            var loadCount = 0
            gateway.editorHandler = {
                loadCount += 1
                if (loadCount == 1) {
                    DarkBudgetEditorStateResult.Loaded(firstState)
                } else {
                    readbackStarted.complete(Unit)
                    readbackGate.await()
                }
            }
            gateway.setHandler = { _, _, _, _ ->
                DarkBudgetWriteResult.Conflict(BudgetFailureCode.BUDGET_REVISION_CONFLICT)
            }
            val controller = DarkBudgetController(gateway, month)
            controller.load()
            assertTrue(controller.openScope(BudgetScope.Total))
            controller.updateLimitText("12.34")

            val pending = async(Dispatchers.Unconfined) { controller.saveLimit() }
            readbackStarted.await()
            assertTrue(controller.submitting)
            assertFalse(controller.saveEnabled)
            assertFalse(controller.closeEnabled)
            assertEquals(DARK_BUDGET_CONFLICT_REFRESHING_MESSAGE, controller.notice)
            assertFalse(controller.notice.orEmpty().contains("已刷新"))
            assertNull(controller.saveLimit())
            assertNull(controller.closeBudget())
            assertEquals(1, gateway.setCalls.size)

            readbackGate.complete(DarkBudgetEditorStateResult.Loaded(secondState))
            assertIs<DarkBudgetWriteResult.Conflict>(pending.await())
            assertFalse(controller.submitting)
            assertEquals("12.34", controller.limitText)
            assertEquals(2L, assertNotNull(controller.editing).revision)
            assertTrue(controller.saveEnabled)
            assertTrue(controller.notice.orEmpty().contains("预算刚被更新"))
        }

    @Test
    fun failedConflictReadbackKeepsDraftOffersRetryAndRestoresEditability() =
        runBlocking {
            val gateway = FakeBudgetGateway()
            val firstState = editorState(DarkBudgetConfigState.Monitored(1_000L), 1L)
            val rebasedState = editorState(DarkBudgetConfigState.Monitored(2_000L), 2L)
            var loadCount = 0
            gateway.editorHandler = {
                loadCount += 1
                when (loadCount) {
                    1 -> DarkBudgetEditorStateResult.Loaded(firstState)
                    2 -> DarkBudgetEditorStateResult.Unavailable("回读失败")
                    else -> DarkBudgetEditorStateResult.Loaded(rebasedState)
                }
            }
            gateway.setHandler = { _, _, _, _ ->
                DarkBudgetWriteResult.Conflict(BudgetFailureCode.BUDGET_REVISION_CONFLICT)
            }
            val controller = DarkBudgetController(gateway, month)
            controller.load()
            assertTrue(controller.openScope(BudgetScope.Total))
            controller.updateLimitText("12.34")

            assertIs<DarkBudgetWriteResult.Conflict>(controller.saveLimit())
            assertNotNull(controller.editing)
            assertEquals("12.34", controller.limitText)
            assertEquals("回读失败", controller.loadError)
            assertEquals("预算已在别处更新，但最新设置读取失败，请点「重试」重新读取；你的输入已保留", controller.notice)
            assertFalse(controller.notice.orEmpty().contains("已刷新"))
            assertTrue(controller.noticeIsError)
            assertFalse(controller.saveEnabled)
            assertFalse(controller.closeEnabled)
            assertNull(controller.saveLimit())
            assertNull(controller.closeBudget())
            assertEquals(1, gateway.setCalls.size)
            assertEquals(0, gateway.closeCalls.size)

            controller.load()
            assertNull(controller.loadError)
            assertEquals(2L, assertNotNull(controller.editing).revision)
            assertEquals("12.34", controller.limitText)
            assertTrue(controller.notice.orEmpty().contains("预算刚被更新"))
            assertFalse(controller.notice.orEmpty().contains("读取失败"))
            assertTrue(controller.saveEnabled)
            assertEquals("12.34", controller.limitText)
        }

    @Test
    fun failedUnknownReadbackKeepsDraftAndFreezeAcrossSheetRecreation() =
        runBlocking {
            val holder = DarkBudgetUnknownFreezeHolder()
            val target =
                BudgetEditTarget(
                    source = BudgetEditSource.Ledger,
                    month = month,
                    ledgerId = ledgerId,
                    recoveryGeneration = 7,
                    openSequence = 1L,
                )
            val firstState = editorState(DarkBudgetConfigState.Monitored(1_000L), 1L)
            val rebasedState = editorState(DarkBudgetConfigState.Monitored(1_000L), 2L)
            val gateway = FakeBudgetGateway()
            var loadCount = 0
            gateway.editorHandler = {
                loadCount += 1
                when (loadCount) {
                    1 -> DarkBudgetEditorStateResult.Loaded(firstState)
                    2 -> DarkBudgetEditorStateResult.Unavailable("回读失败")
                    else -> DarkBudgetEditorStateResult.Loaded(rebasedState)
                }
            }
            gateway.setHandler = { _, _, _, _ -> DarkBudgetWriteResult.Unknown("提交结果未确认，暂勿重复提交") }
            var changedCount = 0
            val controller =
                DarkBudgetController(
                    gateway = gateway,
                    month = month,
                    target = target,
                    unknownFreezeHolder = holder,
                    onBudgetChanged = { changedCount += 1 },
                )
            controller.load()
            assertTrue(controller.openScope(BudgetScope.Total))
            controller.updateLimitText("10.00")

            val result = controller.saveLimit()
            assertIs<DarkBudgetWriteResult.Unknown>(result)
            assertEquals(1, changedCount, "Unknown must refresh shared read surfaces")
            assertEquals("10.00", controller.limitText)
            assertNotNull(controller.editing)
            assertEquals("回读失败", controller.loadError)
            assertEquals("提交结果未确认，最新预算设置读取失败，请点「重试」重新读取；你的输入已保留", controller.notice)
            assertTrue(controller.editingFrozen)
            assertTrue(holder.isFrozen(ledgerId, 7, month, BudgetScope.Total))

            controller.load()
            assertNull(controller.loadError)
            assertEquals(2L, assertNotNull(controller.editing).revision)
            assertEquals("10.00", controller.limitText)
            assertEquals("提交结果未确认，暂勿重复提交", controller.notice)
            assertTrue(controller.editingFrozen)
            assertFalse(controller.saveEnabled)
            assertNull(controller.saveLimit())
            assertEquals(1, gateway.setCalls.size)

            // Dismissing the sheet destroys the controller; reopening must keep the freeze from
            // the shell-scoped holder (including through its saveable encoding) and refuse a
            // duplicate write for the unresolved target.
            val restoredHolder =
                assertNotNull(
                    DarkBudgetUnknownFreezeHolder.saver().restore(holder.encode()),
                )
            assertTrue(restoredHolder.isFrozen(ledgerId, 7, month, BudgetScope.Total))
            val reopened =
                DarkBudgetController(
                    gateway = gateway,
                    month = month,
                    target = target,
                    unknownFreezeHolder = restoredHolder,
                )
            reopened.load()
            assertTrue(reopened.openScope(BudgetScope.Total))
            assertTrue(reopened.editingFrozen)
            assertFalse(reopened.saveEnabled)
            reopened.updateLimitText("10.00")
            assertNull(reopened.saveLimit())
            assertEquals(1, gateway.setCalls.size)

            // A different recovery generation is a new target world and is not frozen.
            val nextGeneration =
                DarkBudgetController(
                    gateway = gateway,
                    month = month,
                    target = target.copy(recoveryGeneration = 8, openSequence = 2L),
                    unknownFreezeHolder = holder,
                )
            nextGeneration.load()
            assertTrue(nextGeneration.openScope(BudgetScope.Total))
            assertFalse(nextGeneration.editingFrozen)
        }

    @Test
    fun frozenWarningPersistsUntilExplicitReconciliationAndThenReenablesSave() =
        runBlocking {
            val holder = DarkBudgetUnknownFreezeHolder()
            val target =
                BudgetEditTarget(
                    source = BudgetEditSource.Ledger,
                    month = month,
                    ledgerId = ledgerId,
                    recoveryGeneration = 7,
                    openSequence = 1L,
                )
            val currentState = editorState(DarkBudgetConfigState.Monitored(1_000L), 1L)
            val gateway = FakeBudgetGateway()
            gateway.editorHandler = { DarkBudgetEditorStateResult.Loaded(currentState) }
            gateway.setHandler = { _, _, _, _ -> DarkBudgetWriteResult.Unknown("提交结果未确认，暂勿重复提交") }
            val controller =
                DarkBudgetController(
                    gateway = gateway,
                    month = month,
                    target = target,
                    unknownFreezeHolder = holder,
                )
            controller.load()
            assertTrue(controller.openScope(BudgetScope.Total))
            controller.updateLimitText("10.00")
            assertIs<DarkBudgetWriteResult.Unknown>(controller.saveLimit())
            assertTrue(controller.editingFrozen)
            assertEquals(DARK_BUDGET_SUBMISSION_FROZEN_MESSAGE, controller.frozenWarning)
            assertFalse(controller.saveEnabled)
            assertTrue(controller.reconcileEnabled)
            assertFalse(holder.isFrozen(ledgerId, 8, month, BudgetScope.Total))

            // Clearing notices, reopening the editor and a successful authoritative read never
            // remove the freeze; only an explicit user reconciliation unlocks the scope.
            controller.clearNotice()
            assertEquals(DARK_BUDGET_SUBMISSION_FROZEN_MESSAGE, controller.frozenWarning)
            controller.cancelEditor()
            assertTrue(controller.openScope(BudgetScope.Total))
            assertEquals(DARK_BUDGET_SUBMISSION_FROZEN_MESSAGE, controller.frozenWarning)
            controller.load()
            assertEquals(DARK_BUDGET_SUBMISSION_FROZEN_MESSAGE, controller.frozenWarning)
            assertTrue(holder.isFrozen(ledgerId, 7, month, BudgetScope.Total))
            assertFalse(controller.saveEnabled)
            assertNull(controller.saveLimit())
            assertEquals(1, gateway.setCalls.size)

            val restoredHolder = assertNotNull(DarkBudgetUnknownFreezeHolder.saver().restore(holder.encode()))
            val reopened =
                DarkBudgetController(
                    gateway = gateway,
                    month = month,
                    target = target,
                    unknownFreezeHolder = restoredHolder,
                )
            reopened.load()
            assertTrue(reopened.openScope(BudgetScope.Total))
            assertEquals(DARK_BUDGET_SUBMISSION_FROZEN_MESSAGE, reopened.frozenWarning)
            assertFalse(reopened.saveEnabled)
            assertTrue(reopened.reconcileEnabled)

            assertTrue(reopened.reconcileFrozenScope())
            assertFalse(reopened.editingFrozen)
            assertNull(reopened.frozenWarning)
            assertFalse(reopened.reconcileEnabled)
            assertFalse(restoredHolder.isFrozen(ledgerId, 7, month, BudgetScope.Total))
            assertEquals(DARK_BUDGET_FROZEN_RECONCILED_MESSAGE, reopened.notice)
            assertTrue(reopened.saveEnabled)
            assertFalse(reopened.reconcileFrozenScope())

            gateway.setHandler = { _, _, _, _ -> DarkBudgetWriteResult.Accepted(1L) }
            assertIs<DarkBudgetWriteResult.Accepted>(reopened.saveLimit())
            assertEquals(2, gateway.setCalls.size)
        }

    @Test
    fun generationAdvancingBeforeUiLandingRejectsBudgetEditor() =
        runBlocking {
            val gateway = FakeBudgetGateway()
            val loadedState = editorState(DarkBudgetConfigState.Monitored(1_000L), 1L)
            gateway.readGeneration = 3
            gateway.currentGeneration = 3
            gateway.editorHandler = {
                gateway.currentGeneration = 4
                DarkBudgetEditorStateResult.Loaded(loadedState)
            }
            val controller = DarkBudgetController(gateway, month)

            controller.load()

            assertNull(controller.state)
            assertEquals(DARK_BUDGET_GENERATION_CHANGED_MESSAGE, controller.loadError)
            assertFalse(controller.loading)
            assertFalse(controller.saveEnabled)
        }

    @Test
    fun cancellationAfterDispatchFreezesScopeAndIsRethrown() =
        runBlocking {
            val holder = DarkBudgetUnknownFreezeHolder()
            val target =
                BudgetEditTarget(
                    source = BudgetEditSource.Ledger,
                    month = month,
                    ledgerId = ledgerId,
                    recoveryGeneration = 7,
                    openSequence = 1L,
                )
            val gateway = FakeBudgetGateway()
            gateway.editorHandler = { DarkBudgetEditorStateResult.Loaded(editorState(DarkBudgetConfigState.Monitored(1_000L), 1L)) }
            gateway.cancelAfterSetDispatch = true
            val controller =
                DarkBudgetController(
                    gateway = gateway,
                    month = month,
                    target = target,
                    unknownFreezeHolder = holder,
                )
            controller.load()
            assertTrue(controller.openScope(BudgetScope.Total))
            controller.updateLimitText("12.34")

            val cancelled =
                assertFailsWith<CancellationException> {
                    controller.saveLimit()
                }

            assertEquals("cancelled after dispatch", cancelled.message)
            assertEquals(1, gateway.setCalls.size)
            assertTrue(holder.isFrozen(ledgerId, 7, month, BudgetScope.Total))
            assertTrue(controller.editingFrozen)
            assertFalse(controller.saveEnabled)
            assertFalse(controller.submitting)
            assertEquals(DARK_BUDGET_WRITE_UNKNOWN_MESSAGE, controller.notice)
            assertTrue(controller.noticeIsError)
            // The pre-write configuration is invalidated: reconciliation must wait for a fresh
            // authoritative read rather than unlocking against stale data once submitting clears.
            assertNull(controller.state)
            assertFalse(controller.reconcileEnabled)
            assertFalse(controller.canReconcileFrozen)
            assertFalse(controller.reconcileFrozenScope())
            assertTrue(controller.editing != null)
        }

    @Test
    fun canceledDispatchRequiresASuccessfulAuthoritativeReadBeforeReconciliation() =
        runBlocking {
            val holder = DarkBudgetUnknownFreezeHolder()
            val target =
                BudgetEditTarget(
                    source = BudgetEditSource.Ledger,
                    month = month,
                    ledgerId = ledgerId,
                    recoveryGeneration = 7,
                    openSequence = 1L,
                )
            val gateway = FakeBudgetGateway()
            gateway.editorHandler =
                { DarkBudgetEditorStateResult.Loaded(editorState(DarkBudgetConfigState.Monitored(1_000L), 1L)) }
            gateway.cancelAfterSetDispatch = true
            val controller =
                DarkBudgetController(
                    gateway = gateway,
                    month = month,
                    target = target,
                    unknownFreezeHolder = holder,
                )
            controller.load()
            assertTrue(controller.openScope(BudgetScope.Total))
            controller.updateLimitText("12.34")
            assertFailsWith<CancellationException> { controller.saveLimit() }
            assertFalse(controller.reconcileEnabled)
            assertFalse(controller.submitting)
            assertTrue(controller.editingFrozen)

            // A failed reread still cannot unlock reconciliation or expose stale state.
            gateway.editorHandler = { DarkBudgetEditorStateResult.Unavailable("回读失败") }
            controller.load()
            assertNull(controller.state)
            assertEquals("回读失败", controller.loadError)
            assertFalse(controller.reconcileEnabled)
            assertFalse(controller.reconcileFrozenScope())
            assertTrue(controller.editingFrozen)
            assertTrue(holder.isFrozen(ledgerId, 7, month, BudgetScope.Total))

            // Only a successful read after the uncertain dispatch enables the unlock action.
            gateway.editorHandler =
                { DarkBudgetEditorStateResult.Loaded(editorState(DarkBudgetConfigState.Monitored(1_000L), 2L)) }
            controller.load()
            assertNotNull(controller.state)
            assertEquals(2L, assertNotNull(controller.editing).revision)
            assertTrue(controller.reconcileEnabled)
            assertTrue(controller.canReconcileFrozen)
            assertTrue(controller.reconcileFrozenScope())
            assertFalse(controller.editingFrozen)
            assertTrue(controller.saveEnabled)
            assertFalse(holder.isFrozen(ledgerId, 7, month, BudgetScope.Total))
        }

    @Test
    fun canceledCloseDispatchAlsoInvalidatesTheReadUntilAFreshReadSucceeds() =
        runBlocking {
            val holder = DarkBudgetUnknownFreezeHolder()
            val target =
                BudgetEditTarget(
                    source = BudgetEditSource.Ledger,
                    month = month,
                    ledgerId = ledgerId,
                    recoveryGeneration = 7,
                    openSequence = 1L,
                )
            val gateway = FakeBudgetGateway()
            gateway.editorHandler =
                { DarkBudgetEditorStateResult.Loaded(editorState(DarkBudgetConfigState.Monitored(1_000L), 1L)) }
            gateway.cancelAfterCloseDispatch = true
            val controller =
                DarkBudgetController(
                    gateway = gateway,
                    month = month,
                    target = target,
                    unknownFreezeHolder = holder,
                )
            controller.load()
            assertTrue(controller.openScope(BudgetScope.Total))

            assertFailsWith<CancellationException> { controller.closeBudget() }
            assertEquals(1, gateway.closeCalls.size)
            assertTrue(controller.editingFrozen)
            assertTrue(holder.isFrozen(ledgerId, 7, month, BudgetScope.Total))
            assertNull(controller.state)
            assertFalse(controller.submitting)
            assertFalse(controller.reconcileEnabled)
            assertFalse(controller.reconcileFrozenScope())

            gateway.editorHandler =
                { DarkBudgetEditorStateResult.Loaded(editorState(DarkBudgetConfigState.Monitored(1_000L), 2L)) }
            controller.load()
            assertNotNull(controller.state)
            assertTrue(controller.reconcileEnabled)
            assertTrue(controller.reconcileFrozenScope())
            assertFalse(controller.editingFrozen)
        }

    @Test
    fun acceptedReadbackSuspensionBlocksOpeningStaleConfigAndRapidMutations() =
        runBlocking {
            val gateway = FakeBudgetGateway()
            val staleState = editorState(DarkBudgetConfigState.Unconfigured, 0L)
            val freshState = editorState(DarkBudgetConfigState.Monitored(1_000L), 1L)
            val readbackStarted = CompletableDeferred<Unit>()
            val readbackGate = CompletableDeferred<DarkBudgetEditorStateResult>()
            var loadCount = 0
            gateway.editorHandler = {
                loadCount += 1
                if (loadCount == 1) {
                    DarkBudgetEditorStateResult.Loaded(staleState)
                } else {
                    readbackStarted.complete(Unit)
                    readbackGate.await()
                }
            }
            gateway.setHandler = { _, _, _, _ -> DarkBudgetWriteResult.Accepted(1L) }
            gateway.closeHandler = { _, _, _ -> DarkBudgetWriteResult.Accepted(1L) }
            val controller = DarkBudgetController(gateway, month)
            controller.load()
            assertTrue(controller.openScope(BudgetScope.Total))
            controller.updateLimitText("10.00")

            val pending = async(Dispatchers.Unconfined) { controller.saveLimit() }
            readbackStarted.await()
            assertTrue(controller.loading)
            assertTrue(controller.submitting)
            assertNull(controller.state)
            assertFalse(controller.openScope(BudgetScope.Total))
            assertNull(controller.saveLimit())
            assertNull(controller.closeBudget())
            assertEquals(0, gateway.closeCalls.size)

            readbackGate.complete(DarkBudgetEditorStateResult.Loaded(freshState))
            assertIs<DarkBudgetWriteResult.Accepted>(pending.await())
            assertFalse(controller.submitting)
            assertFalse(controller.loading)
            assertEquals(1L, assertNotNull(controller.state).total.revision)
            assertEquals("预算已保存", controller.notice)
            assertNull(controller.loadError)
        }
}
