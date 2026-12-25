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
import com.unifiedledger.ui.shell.DARK_BUDGET_INACTIVE_CATEGORY_MESSAGE
import com.unifiedledger.ui.shell.DarkBudgetCategoryChoice
import com.unifiedledger.ui.shell.DarkBudgetConfigState
import com.unifiedledger.ui.shell.DarkBudgetController
import com.unifiedledger.ui.shell.DarkBudgetEditorEntry
import com.unifiedledger.ui.shell.DarkBudgetEditorState
import com.unifiedledger.ui.shell.DarkBudgetEditorStateResult
import com.unifiedledger.ui.shell.DarkBudgetWriteResult
import com.unifiedledger.ui.shell.DarkInsightsGateway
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
        val editorMonths = mutableListOf<YearMonth>()
        val setCalls = mutableListOf<SetCall>()
        val closeCalls = mutableListOf<CloseCall>()

        override suspend fun loadReport(period: P806Period): DarkInsightsReportResult = DarkInsightsReportResult.Unavailable

        override suspend fun loadBudgetEditorState(month: YearMonth): DarkBudgetEditorStateResult {
            editorMonths += month
            return editorHandler(month)
        }

        override suspend fun setBudgetLimit(
            month: YearMonth,
            scope: BudgetScope,
            limitMinorUnits: Long,
            expectedRevision: Long,
        ): DarkBudgetWriteResult {
            setCalls += SetCall(month, scope, limitMinorUnits, expectedRevision)
            return setHandler(month, scope, limitMinorUnits, expectedRevision)
        }

        override suspend fun closeBudget(
            month: YearMonth,
            scope: BudgetScope,
            expectedRevision: Long,
        ): DarkBudgetWriteResult {
            closeCalls += CloseCall(month, scope, expectedRevision)
            return closeHandler(month, scope, expectedRevision)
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
}
