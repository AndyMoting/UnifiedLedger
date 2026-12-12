package com.unifiedledger.ui

import com.unifiedledger.application.AccountCurrencyBalance
import com.unifiedledger.application.ManageableAccountView
import com.unifiedledger.application.P806CalendarCurrencyView
import com.unifiedledger.application.P806CalendarDayView
import com.unifiedledger.application.P806CalendarView
import com.unifiedledger.application.P806Window
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.components.hig.HIG_ACTION_MENU_CANCEL
import com.unifiedledger.ui.components.hig.HIG_ACTION_MENU_TRIGGER
import com.unifiedledger.ui.components.hig.HigActionMenuItem
import com.unifiedledger.ui.components.hig.higActionMenuItemInk
import com.unifiedledger.ui.components.hig.higActionMenuRenderable
import com.unifiedledger.ui.components.hig.higActionMenuStateDescription
import com.unifiedledger.ui.components.hig.higActionMenuTriggerDescription
import com.unifiedledger.ui.components.hig.higCalendarCellFill
import com.unifiedledger.ui.components.hig.higCalendarWeeks
import com.unifiedledger.ui.components.hig.higEmptyStateDescription
import com.unifiedledger.ui.hig.screens.HIG_ACCOUNT_FLOW_TITLE
import com.unifiedledger.ui.hig.screens.HIG_CALENDAR_TITLE
import com.unifiedledger.ui.hig.screens.HIG_CATALOG_ACCOUNTS_SECTION
import com.unifiedledger.ui.hig.screens.HIG_CATALOG_CREATE_ACCOUNT
import com.unifiedledger.ui.hig.screens.HIG_CATALOG_DISABLED_SUFFIX
import com.unifiedledger.ui.hig.screens.HIG_CATALOG_DISMISS
import com.unifiedledger.ui.hig.screens.HIG_CATALOG_EXPENSE_SECTION
import com.unifiedledger.ui.hig.screens.HIG_CATALOG_INCOME_SECTION
import com.unifiedledger.ui.hig.screens.HIG_CATALOG_LOADING_TEXT
import com.unifiedledger.ui.hig.screens.HIG_CATALOG_MERCHANTS_SECTION
import com.unifiedledger.ui.hig.screens.HIG_CATALOG_REFRESH
import com.unifiedledger.ui.hig.screens.HIG_CATALOG_TAGS_SECTION
import com.unifiedledger.ui.hig.screens.HIG_CATALOG_TAG_MERCHANT_LOADING_TEXT
import com.unifiedledger.ui.hig.screens.HIG_CATALOG_TAG_MERCHANT_SECTION
import com.unifiedledger.ui.hig.screens.HIG_DRILLDOWN_TITLE
import com.unifiedledger.ui.hig.screens.HIG_FLOW_END
import com.unifiedledger.ui.hig.screens.HIG_FLOW_LOADING_MORE
import com.unifiedledger.ui.hig.screens.HIG_FLOW_LOAD_MORE
import com.unifiedledger.ui.hig.screens.HIG_FLOW_RETRY
import com.unifiedledger.ui.hig.screens.HIG_FLOW_RETRY_MORE
import com.unifiedledger.ui.hig.screens.HIG_RECYCLE_BIN_TITLE
import com.unifiedledger.ui.hig.screens.HIG_RECYCLE_REASON_PREFIX
import com.unifiedledger.ui.hig.screens.HIG_RECYCLE_RESTORE_ACTION
import com.unifiedledger.ui.hig.screens.HIG_RECYCLE_VOID_TIME_PREFIX
import com.unifiedledger.ui.hig.screens.HigCatalogActionKind
import com.unifiedledger.ui.hig.screens.higCatalogAccountActions
import com.unifiedledger.ui.hig.screens.higCatalogAccountLines
import com.unifiedledger.ui.hig.screens.higCatalogGroupActions
import com.unifiedledger.ui.hig.screens.higCatalogItemActions
import com.unifiedledger.ui.hig.screens.higCatalogItemTitle
import com.unifiedledger.ui.hig.screens.higCatalogLeafActions
import com.unifiedledger.ui.hig.screens.higCatalogManagementBackText
import com.unifiedledger.ui.hig.screens.higDrilldownDayHeaderText
import com.unifiedledger.ui.hig.screens.higFlowDayHeaderText
import com.unifiedledger.ui.hig.screens.higFlowFooterText
import com.unifiedledger.ui.hig.screens.higFlowRowMaskingAmountText
import com.unifiedledger.ui.hig.screens.higMaskAmountSegment
import com.unifiedledger.ui.hig.screens.higRecycleBinActionsFor
import com.unifiedledger.ui.theme.UiDesignFamily
import com.unifiedledger.ui.theme.higTokens
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * S4-3's presentation projections (G1–G8 of `local/artifacts/hig-s4-3/task-book.md`).
 *
 * The six faces are thin renderers over the P8 bodies' own pure decisions, so the reachable claims
 * without a Compose harness are: the verbatim page/section words (D-S4-3-2), the counts and day-header
 * literals the two families share, the empty-state sentences, the four manual-footer states, the
 * action-availability projections the row menus render (D-S4-3-6), the management surface's three-state
 * decision (D-S4-3-3) and the calendar cell's "never fabricate a zero" rule (G4). Nothing here touches
 * an existing assertion.
 */
class HigS4FlowScreensTest {
    private val tokens = higTokens(dark = false)
    private val cny = CurrencyUnit("CNY", 2)

    @Test
    fun everyFlowPageKeepsTheP8BodiesOwnWords() {
        // D-S4-3-2: no new copy — each heading and section title is the P8 body's own literal.
        assertEquals("账户流水", HIG_ACCOUNT_FLOW_TITLE)
        assertEquals("报表明细", HIG_DRILLDOWN_TITLE)
        assertEquals("收支日历", HIG_CALENDAR_TITLE)
        assertEquals("回收站", HIG_RECYCLE_BIN_TITLE)
        assertEquals("账户", HIG_CATALOG_ACCOUNTS_SECTION)
        assertEquals("支出分类", HIG_CATALOG_EXPENSE_SECTION)
        assertEquals("收入分类", HIG_CATALOG_INCOME_SECTION)
        assertEquals("标签", HIG_CATALOG_TAGS_SECTION)
        assertEquals("商家", HIG_CATALOG_MERCHANTS_SECTION)
        assertEquals("新增账户", HIG_CATALOG_CREATE_ACCOUNT)
        assertEquals(" 已停用", HIG_CATALOG_DISABLED_SUFFIX)
        assertEquals("原因：", HIG_RECYCLE_REASON_PREFIX)
        assertEquals("作废时间：", HIG_RECYCLE_VOID_TIME_PREFIX)
        assertEquals("恢复", HIG_RECYCLE_RESTORE_ACTION)
        assertEquals("重试", HIG_FLOW_RETRY)
        assertEquals("更多操作", HIG_ACTION_MENU_TRIGGER)
        assertEquals("关闭菜单", HIG_ACTION_MENU_CANCEL)
    }

    @Test
    fun theCountsAndDayHeadersKeepTheP8Literals() {
        // G1/G2/G3: the count lines and the two day-header sentences are the P8 bodies' own builders.
        assertEquals("7 条账户变动", accountFlowCountText(7))
        assertEquals("共 3 笔明细", p806DrilldownCountText(3))
        val day = LocalDate(2026, Month.DECEMBER, 10)
        assertEquals("▾ 2026-12-10 · 3 笔", higFlowDayHeaderText(expanded = true, date = day, count = 3))
        assertEquals("▸ 2026-12-10 · 3 笔", higFlowDayHeaderText(expanded = false, date = day, count = 3))
        assertEquals("2026-12-10 · 3 笔", higDrilldownDayHeaderText(date = day, count = 3))
    }

    @Test
    fun theEmptyStatesKeepTheP8SentencesAsTheOneAnnouncement() {
        // G8 空态: every face states the P8 body's own sentence, and the §9.22 block announces it once.
        assertEquals(ACCOUNT_FLOW_EMPTY_TEXT, higEmptyStateDescription(ACCOUNT_FLOW_EMPTY_TEXT, ""))
        assertEquals(P806_DRILLDOWN_EMPTY_TEXT, higEmptyStateDescription(P806_DRILLDOWN_EMPTY_TEXT, ""))
        assertEquals(P8_SEARCH_EMPTY_TEXT, higEmptyStateDescription(P8_SEARCH_EMPTY_TEXT, ""))
        assertEquals(P806_CALENDAR_EMPTY_TEXT, higEmptyStateDescription(P806_CALENDAR_EMPTY_TEXT, ""))
        assertEquals(RECYCLE_BIN_EMPTY_TEXT, higEmptyStateDescription(RECYCLE_BIN_EMPTY_TEXT, ""))
        assertEquals("该账户暂无流水。", ACCOUNT_FLOW_EMPTY_TEXT)
        assertEquals("该条件下暂无明细。", P806_DRILLDOWN_EMPTY_TEXT)
        assertEquals("没有找到匹配的交易。", P8_SEARCH_EMPTY_TEXT)
        assertEquals("该月暂无收支。", P806_CALENDAR_EMPTY_TEXT)
        assertEquals("回收站为空：没有被作废的交易。", RECYCLE_BIN_EMPTY_TEXT)
    }

    @Test
    fun theManualFooterKeepsTheFourPagedStates() {
        // D-S4-3-4: the same four words the P8 `P8FlowFooter` renders, with no automatic continuation.
        assertEquals(HIG_FLOW_LOADING_MORE, higFlowFooterText(FlowFooterState.LOADING))
        assertEquals(HIG_FLOW_RETRY_MORE, higFlowFooterText(FlowFooterState.RETRY))
        assertEquals(HIG_FLOW_LOAD_MORE, higFlowFooterText(FlowFooterState.FETCH_MORE))
        assertEquals(HIG_FLOW_END, higFlowFooterText(FlowFooterState.END))
        assertEquals("正在加载更多…", HIG_FLOW_LOADING_MORE)
        // D-375 第 13 条：失败文案只陈述状态，旧的「加载失败，点击重试」去掉操作说明——重试入口是它
        // 下面那一行独立的「重试」键（HIG_FLOW_RETRY），所以断言的词随之变短。
        assertEquals("加载失败", HIG_FLOW_RETRY_MORE)
        assertEquals("加载更多", HIG_FLOW_LOAD_MORE)
        assertEquals("已到末页", HIG_FLOW_END)
    }

    @Test
    fun theRecycleBinOffersOnlyTheExistingRestoreAction() {
        // D-S4-3-6: the action list follows the ONE admissibility fact, and the inadmissible row states
        // its typed rejection instead of offering a dead key.
        assertEquals(listOf("恢复"), higRecycleBinActionsFor(admissible = true))
        assertEquals(emptyList(), higRecycleBinActionsFor(admissible = false))
    }

    @Test
    fun theManagementRowsOfferTheP8ActionsInTheSameOrder() {
        // D-S4-3-6: every menu item is a MOVED action with its P8 word and the P8 body's position.
        assertEquals(listOf("改名", "停用", "置顶"), higCatalogAccountActions(active = true, pinned = false).map { it.label })
        assertEquals(listOf("改名", "启用", "取消置顶"), higCatalogAccountActions(active = false, pinned = true).map { it.label })
        assertEquals(
            listOf("追加二级", "改名", "停用", "删除", "置顶"),
            higCatalogGroupActions(active = true, pinned = false).map { it.label },
        )
        // C-8: a disabled level-1 group offers the existing 整组启用 (not a single-row 启用).
        val disabledGroup = higCatalogGroupActions(active = false, pinned = false)
        assertEquals("整组启用", disabledGroup[2].label)
        assertEquals(HigCatalogActionKind.ENABLE_GROUP, disabledGroup[2].kind)
        assertEquals(HigCatalogActionKind.TOGGLE_ACTIVE, higCatalogGroupActions(active = true, pinned = false)[2].kind)
        assertEquals(listOf("改名", "停用", "删除", "置顶"), higCatalogLeafActions(active = true, pinned = false).map { it.label })
        assertEquals(listOf("改名", "启用", "删除"), higCatalogItemActions(active = false).map { it.label })
        // The delete word is the only destructive one; every other action keeps the label ink.
        assertTrue(higCatalogLeafActions(active = true, pinned = false).any { it.kind == HigCatalogActionKind.DELETE })
    }

    @Test
    fun theManagementAccountRowMasksItsBalanceAtTheOnePlaceItBecomesText() {
        // D-S4-3-5: the account row's visible title/value pair goes through the mask, and the title keeps
        // the P8 body's 「名称（类型）」 + 已停用 shape.
        val account =
            ManageableAccountView(
                accountId = AccountId("account-1"),
                name = "招行",
                kind = AccountKind.ASSET,
                currency = cny,
                active = true,
                balanceMinorUnits = 1_200L,
            )
        val balance =
            AccountCurrencyBalance(
                accountId = AccountId("account-1"),
                currency = cny,
                ledgerSignedMinorUnits = 1_200L,
                displayMinorUnits = 1_200L,
            )
        assertEquals("招行（资产）", higCatalogAccountLines(account, balance, masked = false).title)
        assertEquals("CNY 12.00", higCatalogAccountLines(account, balance, masked = false).value)
        assertEquals("CNY ••••", higCatalogAccountLines(account, balance, masked = true).value)
        assertEquals(
            "招行（资产） 已停用",
            higCatalogAccountLines(account.copy(active = false), balance, masked = false).title,
        )
    }

    @Test
    fun theCatalogSurfaceIsThreeStates() {
        // D-S4-3-3: HIG + accounts page → the §10.2 face; HIG + management route → the §10.7 face;
        // everything else keeps the P8 body. The S3-3 one-boolean view delegates to the same decision.
        assertEquals(HigCatalogSurface.P8, higCatalogSurface(UiDesignFamily.P8, catalogManagementSurface = false))
        assertEquals(HigCatalogSurface.P8, higCatalogSurface(UiDesignFamily.P8, catalogManagementSurface = true))
        assertEquals(HigCatalogSurface.ACCOUNTS, higCatalogSurface(UiDesignFamily.HIG, catalogManagementSurface = false))
        assertEquals(HigCatalogSurface.MANAGEMENT, higCatalogSurface(UiDesignFamily.HIG, catalogManagementSurface = true))
        assertTrue(higAccountsSurfaceActive(UiDesignFamily.HIG, catalogManagementSurface = false))
        assertFalse(higAccountsSurfaceActive(UiDesignFamily.HIG, catalogManagementSurface = true))
        assertFalse(higAccountsSurfaceActive(UiDesignFamily.P8, catalogManagementSurface = false))
    }

    @Test
    fun aCalendarCellNeverFabricatesAZero() {
        // G4: a real zero day states its date only (no `0.00` line, no count line); a date without a
        // payload says 无数据; the level-0 cell paints no fill; every amount line is masked.
        val view =
            P806CalendarView(
                ledgerId = LedgerId("ledger-1"),
                month = YearMonth(2026, Month.DECEMBER),
                axis = listOf(cny),
                days =
                    listOf(
                        calendarDay(dayOfMonth = 1, count = 0, expense = 0L),
                        calendarDay(dayOfMonth = 2, count = 2, expense = 5_000L),
                    ),
            )
        val weeks = higCalendarWeeks(view, UiPresentationProfile.ANDROID, masked = true)
        val cells = weeks.flatten().filterNotNull()
        assertEquals(31, cells.size)
        assertEquals(0, weeks.flatten().size % 7)
        assertEquals(weeks.flatten().size - 31, weeks.flatten().count { cell -> cell == null })
        val zero = cells.first { cell -> cell.date.dayOfMonth == 1 }
        assertEquals(emptyList(), zero.amountLines)
        assertNull(zero.countText)
        assertEquals(0, zero.level)
        val active = cells.first { cell -> cell.date.dayOfMonth == 2 }
        assertTrue(active.amountLines.isNotEmpty())
        assertTrue(active.amountLines.all { line -> line.contains("••••") })
        assertTrue(active.amountLines.none { line -> line.contains("50.00") })
        assertTrue(active.level in 1..4)
        assertTrue(active.description.contains("共 2 笔"))
        assertNull(higCalendarCellFill(tokens, level = 0))
        assertTrue(higCalendarCellFill(tokens, level = 4) != null)
    }

    @Test
    fun theActionMenuPaintsNothingWithoutItemsAndSplitsItsInk() {
        // G7: an empty item list is not a dead trigger, and a destructive item takes §4.2's negativeInk
        // while every other item keeps the label ink — both read from the token layer, never a literal.
        assertFalse(higActionMenuRenderable(emptyList()))
        assertTrue(higActionMenuRenderable(listOf(HigActionMenuItem("恢复", onClick = {}))))
        assertEquals(tokens.negativeInk, higActionMenuItemInk(tokens, HigActionMenuItem("删除", onClick = {}, destructive = true)))
        assertEquals(tokens.label, higActionMenuItemInk(tokens, HigActionMenuItem("改名", onClick = {})))
    }

    @Test
    fun theMaskHidesTheAmountRunAndNothingElse() {
        // r1 P1-1: the account-flow compound sentences mask the AMOUNT RUN only, so the 资金发生日期 and the
        // account name TalkBack reads are the digits the row shows (§13 同源). `maskAmountText` itself would
        // blank a date, which is exactly why the segment — not the sentence — is masked.
        val plain = formatMinorUnits(-1_234L, 2)
        val sentence = "支出，资金发生日期 2026-12-09，备注 午餐；招行6888 $plain CNY"
        val maskedSentence = higMaskAmountSegment(sentence, plain, masked = true)
        assertEquals("支出，资金发生日期 2026-12-09，备注 午餐；招行6888 ${maskAmountText(plain)} CNY", maskedSentence)
        assertTrue(maskedSentence.contains("2026-12-09"))
        assertTrue(maskedSentence.contains("招行6888"))
        assertFalse(maskedSentence.contains(plain))
        // Masking off is the identity, so the P8 sentence stays byte-identical.
        assertEquals(sentence, higMaskAmountSegment(sentence, plain, masked = false))
        // The shared flow row pushes the mask INTO the amount formatter the P8 builders already accept.
        val maskedLine =
            flowRowPostingLineText("招行6888", -1_234L, 2, "CNY", higFlowRowMaskingAmountText(::formatMinorUnits, masked = true))
        assertEquals("招行6888 ${maskAmountText(plain)} CNY", maskedLine)
        assertTrue(maskedLine.contains("招行6888"))
        assertFalse(maskedLine.contains(plain))
        assertEquals(
            "招行6888 $plain CNY",
            flowRowPostingLineText("招行6888", -1_234L, 2, "CNY", higFlowRowMaskingAmountText(::formatMinorUnits, masked = false)),
        )
    }

    @Test
    fun theManagementSuffixesAndTheMenuStateKeepTheirVerbatimWords() {
        // r1 P2-1: a tag/merchant row uses the management face's 「 已停用」, never the search face's
        // parenthesised form.
        assertEquals("咖啡 已停用", higCatalogItemTitle(name = "咖啡", active = false))
        assertEquals("咖啡", higCatalogItemTitle(name = "咖啡", active = true))
        // r1 P2-2: an unlanded tag/merchant authority still states the P8 card title above its sentence.
        assertEquals("标签与商家", HIG_CATALOG_TAG_MERCHANT_SECTION)
        assertEquals("标签与商家目录载入中…", HIG_CATALOG_TAG_MERCHANT_LOADING_TEXT)
        // r1 P2-3 / N17: the trigger's announced name and its open/closed state.
        assertEquals("更多操作", higActionMenuTriggerDescription("更多操作"))
        assertEquals("已展开", higActionMenuStateDescription(expanded = true))
        assertEquals("已收起", higActionMenuStateDescription(expanded = false))
    }

    @Test
    fun theManagementPageStatesItsBackAndLoadingLines() {
        // D-375 第 13 条：加载文案只陈述状态，不写「请点击刷新目录」这类操作说明。
        assertEquals("正在读取目录…", HIG_CATALOG_LOADING_TEXT)
        // The page's 返回 row reuses the pushed-page prefix over the accounts tab's own title — one
        // phrasing of 返回 for the family, no second word invented for this page.
        assertEquals("‹ 账户", higCatalogManagementBackText())
        assertEquals(HIG_CATALOG_REFRESH, "刷新目录")
        assertEquals(HIG_CATALOG_DISMISS, "知道了")
    }

    private fun calendarDay(
        dayOfMonth: Int,
        count: Int,
        expense: Long,
    ): P806CalendarDayView =
        P806CalendarDayView(
            date = LocalDate(2026, Month.DECEMBER, dayOfMonth),
            window = P806Window(startEpochNanos = 1_000L, endEpochNanos = 2_000L),
            currencies = listOf(P806CalendarCurrencyView(currency = cny, ordinaryIncomeMinorUnits = 0L, netExpenseMinorUnits = expense)),
            transactionCount = count,
        )
}
