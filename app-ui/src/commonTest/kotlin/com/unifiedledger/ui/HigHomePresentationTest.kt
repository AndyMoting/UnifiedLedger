package com.unifiedledger.ui

import com.unifiedledger.application.LedgerCurrentStateReadPort
import com.unifiedledger.application.MonthlyActivity
import com.unifiedledger.application.MonthlyCurrencyActivity
import com.unifiedledger.application.PresentationCategory
import com.unifiedledger.application.PresentationSummaryLabel
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.ui.components.hig.HIG_ENTRY_UNCLASSIFIED_LABEL
import com.unifiedledger.ui.components.hig.HigEntryRowVariant
import com.unifiedledger.ui.components.hig.higEntryChips
import com.unifiedledger.ui.components.hig.higEntryRowDescription
import com.unifiedledger.ui.components.hig.higEntryRowShowsChips
import com.unifiedledger.ui.components.hig.higEntryRowTimeLines
import com.unifiedledger.ui.components.hig.higEntryRowVariant
import com.unifiedledger.ui.components.hig.higLedgerPickerDescription
import com.unifiedledger.ui.components.hig.higLedgerSubtitleEntryEnabled
import com.unifiedledger.ui.components.hig.higMaskedAmount
import com.unifiedledger.ui.components.hig.higSummaryPresentation
import com.unifiedledger.ui.hig.screens.HIG_EMPTY_LEDGER_BODY
import com.unifiedledger.ui.hig.screens.HIG_EMPTY_LEDGER_TITLE
import com.unifiedledger.ui.hig.screens.HIG_FLOW_LOADING_TEXT
import com.unifiedledger.ui.hig.screens.HIG_FLOW_RETRY_TEXT
import com.unifiedledger.ui.hig.screens.HIG_HOME_TITLE
import com.unifiedledger.ui.hig.screens.HigFlowFooter
import com.unifiedledger.ui.hig.screens.higDayShowsTotal
import com.unifiedledger.ui.hig.screens.higFlowFooter
import com.unifiedledger.ui.hig.screens.higMaskedAmountNullable
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * G8's home presentation projection (spec §10.1, §9.7, §9.8, §9.9, §12.5; D-S3-2-2…D-S3-2-7): the
 * summary card's rows, the row variants and chips, the frozen copy the HIG branch reuses, the mask
 * adoption at the render site and the flow footer. Everything is pure — no composition, no device.
 */
class HigHomePresentationTest {
    // ---- §9.9 summary card ----

    @Test
    fun theSummaryRowsCarryTheThreeFrozenValuesPerCurrency() {
        val presentation = higSummaryPresentation(activity(), reloadRequired = false)
        assertNull(presentation.placeholder)
        assertEquals(1, presentation.rows.size)
        val row = presentation.rows.single()
        assertEquals("CNY", row.currencyCode)
        assertEquals("135.00 CNY", row.balanceText)
        assertEquals("30.00 CNY", row.netExpenseText)
        assertEquals("105.00 CNY", row.ordinaryIncomeText)
    }

    @Test
    fun theSummaryLabelsAreTheFrozenSummaryVocabulary() {
        // §9.9's three captions ARE the display contract's words — the HIG card introduces no fourth set.
        assertEquals("结余", PresentationSummaryLabel.BALANCE.text)
        assertEquals("净支出（含退款）", PresentationSummaryLabel.NET_EXPENSE.text)
        assertEquals("普通收入", PresentationSummaryLabel.ORDINARY_INCOME.text)
    }

    @Test
    fun aMonthThatMayNotStateAmountsShowsTheDashAndTheFrozenRegionCopy() {
        val awaiting = higSummaryPresentation(null, reloadRequired = false)
        assertTrue(awaiting.rows.isEmpty())
        assertEquals("暂无月度数据。", awaiting.placeholder)

        val notLoaded = higSummaryPresentation(activity(), reloadRequired = true)
        assertTrue(notLoaded.rows.isEmpty())
        assertEquals("月度数据未加载——请重新选择月份。", notLoaded.placeholder)
        assertEquals(true, notLoaded.showsReload)

        val unreloadable = higSummaryPresentation(activity(), reloadRequired = true, reloadPossible = false)
        assertEquals("月度数据未加载，且当前无法重新选择月份。", unreloadable.placeholder)
        assertEquals(false, unreloadable.showsReload)
    }

    @Test
    fun aLoadedMonthWithNoMovementStillSaysWhyThereIsNoAmount() {
        val empty = higSummaryPresentation(activity(transactionCount = 0), reloadRequired = false)
        assertTrue(empty.rows.isEmpty())
        assertEquals("2026-12：该月无交易。", empty.placeholder)
        assertEquals(false, empty.showsReload)
    }

    // ---- D-S3-2-7 mask adoption ----

    @Test
    fun theRenderSiteMasksOnlyWhenTheLocalSaysSo() {
        assertEquals("-12.34 CNY", higMaskedAmount("-12.34 CNY", masked = false))
        assertEquals("-•••• CNY", higMaskedAmount("-12.34 CNY", masked = true))
        // The sign and the currency code survive masking; the magnitude never does.
        assertEquals("•••• USD", higMaskedAmount("1,234.56 USD", masked = true))
        assertNull(higMaskedAmountNullable(null, masked = true))
        assertEquals("-•••• CNY", higMaskedAmountNullable("-12.34 CNY", masked = true))
    }

    // ---- §9.7 row variants ----

    @Test
    fun theFourVariantsComeFromTheKindAlone() {
        assertEquals(HigEntryRowVariant.EXPENSE, higEntryRowVariant(TransactionKind.EXPENSE))
        assertEquals(HigEntryRowVariant.INCOME, higEntryRowVariant(TransactionKind.INCOME))
        assertEquals(HigEntryRowVariant.REFUND, higEntryRowVariant(TransactionKind.REFUND_RECEIPT))
        assertEquals(HigEntryRowVariant.TRANSFER, higEntryRowVariant(TransactionKind.ACCOUNT_TRANSFER))
        // Every kind outside the frozen ordinary flow keeps the neutral face (no invented fifth variant).
        assertEquals(HigEntryRowVariant.TRANSFER, higEntryRowVariant(TransactionKind.OPENING_BALANCE))
        assertEquals(HigEntryRowVariant.TRANSFER, higEntryRowVariant(TransactionKind.LEND))
    }

    @Test
    fun onlyTheTransferVariantDropsItsChips() {
        assertTrue(higEntryRowShowsChips(HigEntryRowVariant.EXPENSE))
        assertTrue(higEntryRowShowsChips(HigEntryRowVariant.INCOME))
        assertTrue(higEntryRowShowsChips(HigEntryRowVariant.REFUND))
        assertEquals(false, higEntryRowShowsChips(HigEntryRowVariant.TRANSFER))
    }

    // ---- §9.8 chips ----

    @Test
    fun threeBadgesPlusTheOverflowAndTheUnclassifiedChip() {
        val badges =
            listOf(
                badge("cat-food", "餐饮"),
                badge("cat-traffic", "交通"),
                badge("cat-shop", "购物"),
            )
        val chips = higEntryChips(badges, remainingBadgesText = "其余 2 个", hasUnclassified = true)
        assertEquals(listOf("#餐饮", "#交通", "#购物", "其余 2 个", HIG_ENTRY_UNCLASSIFIED_LABEL), chips.map { chip -> chip.label })
        assertEquals(badgeSlot("cat-food"), chips[0].slot)
        assertNull(chips[3].slot, "the overflow chip never claims a slot colour")
        assertNull(chips[4].slot, "the missing-value chip never claims a slot colour")
    }

    @Test
    fun aRowWithoutBadgesHasNoChipsAtAll() {
        assertTrue(higEntryChips(emptyList(), remainingBadgesText = null, hasUnclassified = false).isEmpty())
        assertEquals(listOf(HIG_ENTRY_UNCLASSIFIED_LABEL), higEntryChips(emptyList(), null, hasUnclassified = true).map { chip -> chip.label })
    }

    @Test
    fun theRowSentenceCarriesTheSameValuesInReadingOrder() {
        val description =
            higEntryRowDescription(
                title = "午饭",
                chipLabels = listOf("#餐饮"),
                statisticsText = "2026-12-09T10:47",
                occurredText = "2026-12-09T10:40",
                amountTexts = listOf("-12.34 CNY"),
                amountAbsenceText = null,
            )
        assertEquals("午饭；#餐饮；发生时间 2026-12-09 10:40；统计时间 2026-12-09 10:47；-12.34 CNY", description)
        // B4: equal occurred/statistics times collapse to one normalized line without role prefixes.
        val sameTime =
            higEntryRowDescription(
                title = "午饭",
                chipLabels = emptyList(),
                statisticsText = "2026-12-09T10:47",
                occurredText = "2026-12-09T10:47",
                amountTexts = listOf("-12.34 CNY"),
                amountAbsenceText = null,
            )
        assertEquals("午饭；2026-12-09 10:47；-12.34 CNY", sameTime)
        assertEquals(listOf("2026-12-09 10:47"), higEntryRowTimeLines("2026-12-09T10:47", "2026-12-09T10:47"))
        // An amount-less row announces the projection's own absence word instead of a number.
        val absent =
            higEntryRowDescription(
                title = "转账",
                chipLabels = emptyList(),
                statisticsText = "2026-12-09T10:47",
                occurredText = "2026-12-09T10:40",
                amountTexts = emptyList(),
                amountAbsenceText = "未加载",
            )
        assertTrue(absent.endsWith("；未加载"))
    }

    // ---- §10.1 frozen copy / entries ----

    @Test
    fun theHomeCopyIsTheFrozenProductVocabulary() {
        assertEquals("首页", HIG_HOME_TITLE)
        assertEquals("账本为空，还没有任何交易。", HIG_EMPTY_LEDGER_TITLE)
        assertEquals("点右下角 ＋ 记第一笔", HIG_EMPTY_LEDGER_BODY)
        assertEquals("正在加载更多…", HIG_FLOW_LOADING_TEXT)
        assertEquals("加载失败", HIG_FLOW_RETRY_TEXT)
        // D-S3-2-9: the subtitle entry announces the frozen P8 ledger-chip sentence.
        assertEquals("当前账本 ledger · 2026-12，点按切换", higLedgerPickerDescription("ledger · 2026-12"))
    }

    @Test
    fun theFlowFooterKeepsTheThreeStatesThatAskSomethingOfTheUser() {
        assertEquals(HigFlowFooter.NONE, higFlowFooter(FlowRowsView(rows = emptyList(), nextCursor = null)))
        assertEquals(HigFlowFooter.LOADING, higFlowFooter(FlowRowsView(loadingMore = true)))
        assertEquals(HigFlowFooter.RETRY, higFlowFooter(FlowRowsView(loadFailed = true)))
        assertEquals(
            HigFlowFooter.FETCH_MORE,
            higFlowFooter(FlowRowsView(nextCursor = LedgerCurrentStateReadPort.LedgerFlowCursor(1L, "tx"))),
        )
    }

    @Test
    fun onlyAPartiallyLoadedOldestDayWithholdsItsTotal() {
        // r1 P2-6: pages arrive newest-first, so while a next page exists the OLDEST loaded day group may
        // still be extended; its sum would change under the reader and read as final. Every other group is
        // complete, and the last page states every total.
        assertTrue(higDayShowsTotal(hasMorePages = false, isOldestGroup = true), "the last page states every total")
        assertTrue(higDayShowsTotal(hasMorePages = false, isOldestGroup = false))
        assertTrue(higDayShowsTotal(hasMorePages = true, isOldestGroup = false), "a complete day group keeps its total")
        assertTrue(!higDayShowsTotal(hasMorePages = true, isOldestGroup = true), "the possibly-extended oldest group withholds it")
    }

    @Test
    fun theLedgerEntryIsLiveOnlyWhenTheHostWiredIt() {
        // r1 P2-13 (D-S3-2-9): the subtitle is a clickable, roled, 48dp region ONLY with a callback; a null
        // callback leaves a plain two-line block with no target and no dead arrow.
        assertTrue(higLedgerSubtitleEntryEnabled(onSubtitleClick = {}))
        assertTrue(!higLedgerSubtitleEntryEnabled(onSubtitleClick = null))
    }

    // ---- fixtures -------------------------------------------------------------------------

    private fun activity(transactionCount: Int = 3): MonthlyActivity =
        MonthlyActivity(
            ledgerId = LedgerId("ledger-home"),
            month = YearMonth(2026, 12),
            currencies =
                listOf(
                    MonthlyCurrencyActivity(
                        currency = cny,
                        ordinaryIncomeMinorUnits = 10_500L,
                        netExpenseMinorUnits = 3_000L,
                        balanceMinorUnits = 13_500L,
                        positiveExpenseMinorUnits = 3_000L,
                        refundMinorUnits = 0L,
                        transactionCount = transactionCount,
                        countByKind = emptyMap(),
                    ),
                ),
            expenseCategories = emptyList(),
            incomeCategories = emptyList(),
        )

    private fun badge(
        id: String,
        name: String,
    ): PresentationCategory =
        PresentationCategory(
            categoryId = CategoryId(id),
            name = name,
            parentName = null,
            pathText = name,
            displayName = name,
        )

    private fun badgeSlot(id: String): Int = homeBadgeTintSlot(CategoryId(id), 8)

    private companion object {
        val cny: CurrencyUnit = CurrencyUnit("CNY", 2)
    }
}
