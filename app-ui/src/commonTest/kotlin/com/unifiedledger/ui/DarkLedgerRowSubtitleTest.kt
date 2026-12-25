package com.unifiedledger.ui

import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.shell.DarkLedgerAmountLine
import com.unifiedledger.ui.shell.DarkLedgerEntryItem
import com.unifiedledger.ui.shell.darkEntrySubtitleLine
import com.unifiedledger.ui.shell.darkLedgerSignedRowAmount
import com.unifiedledger.ui.shell.darkNormalizeCategoryBadge
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.time.Instant

class DarkLedgerRowSubtitleTest {
    @Test
    fun subtitleCombinesCategoryAndAccountWithoutStatisticsNoise() {
        val item =
            sampleItem(
                title = "午餐",
                kindLabel = "支出",
                categoryBadges = listOf("餐饮"),
                amountLines = listOf(DarkLedgerAmountLine("微信零钱", -3500L, CurrencyUnit("CNY", 2))),
            )
        val subtitle = darkEntrySubtitleLine(item)
        assertEquals("餐饮 · 微信零钱", subtitle)
        assertFalse(subtitle.orEmpty().contains("统计"))
    }

    @Test
    fun subtitleDeduplicatesAccountsAndFallsBackToKindLabelWhenUncategorized() {
        val transfer =
            sampleItem(
                title = "还信用卡",
                kindLabel = "转账",
                categoryBadges = emptyList(),
                amountLines =
                    listOf(
                        DarkLedgerAmountLine("招商银行", -50000L, CurrencyUnit("CNY", 2)),
                        DarkLedgerAmountLine("招商信用卡", 50000L, CurrencyUnit("CNY", 2)),
                        DarkLedgerAmountLine("招商银行", -100L, CurrencyUnit("CNY", 2)),
                    ),
            )
        assertEquals("转账 · 招商银行 / 招商信用卡", darkEntrySubtitleLine(transfer))

        val unclassified =
            sampleItem(
                title = "杂项",
                kindLabel = "支出",
                categoryBadges = emptyList(),
                hasUnclassified = true,
                amountLines = listOf(DarkLedgerAmountLine("现金", -1200L, CurrencyUnit("CNY", 2))),
            )
        assertEquals("未分类 · 现金", darkEntrySubtitleLine(unclassified))

        val bare =
            sampleItem(
                title = "支出",
                kindLabel = "支出",
                categoryBadges = emptyList(),
                amountLines = emptyList(),
            )
        assertNull(darkEntrySubtitleLine(bare))
    }

    @Test
    fun subtitleNeverDuplicatesParentChildCategoryOrTitleCategory() {
        assertEquals("#微信红包", darkNormalizeCategoryBadge("#微信红包 > 微信红包"))
        assertEquals("#餐饮 > 午餐", darkNormalizeCategoryBadge("#餐饮 > 午餐"))
        assertEquals("餐饮", darkNormalizeCategoryBadge("餐饮"))

        val duplicated =
            sampleItem(
                title = "微信红包",
                kindLabel = "支出",
                categoryBadges = listOf("#微信红包 > 微信红包"),
                amountLines = listOf(DarkLedgerAmountLine("微信零钱", -1200L, CurrencyUnit("CNY", 2))),
            )
        val subtitle = darkEntrySubtitleLine(duplicated)
        assertFalse(subtitle.orEmpty().contains("微信红包 > 微信红包"))
        assertEquals("支出 · 微信零钱", subtitle)

        val titleMatchesCategory =
            sampleItem(
                title = "餐饮",
                kindLabel = "支出",
                categoryBadges = listOf("#餐饮"),
                amountLines = listOf(DarkLedgerAmountLine("现金", -800L, CurrencyUnit("CNY", 2))),
            )
        assertEquals("支出 · 现金", darkEntrySubtitleLine(titleMatchesCategory))
    }

    @Test
    fun rowAmountsCarryExplicitIncomeAndExpenseSigns() {
        assertEquals("+35.00 CNY", darkLedgerSignedRowAmount(3500L, "35.00 CNY", masked = false))
        assertEquals("-35.00 CNY", darkLedgerSignedRowAmount(-3500L, "-35.00 CNY", masked = false))
        assertEquals("0.00 CNY", darkLedgerSignedRowAmount(0L, "0.00 CNY", masked = false))
        val maskedIncome = darkLedgerSignedRowAmount(3500L, "35.00 CNY", masked = true)
        assertEquals(true, maskedIncome.startsWith("+"))
        assertFalse(maskedIncome.any { it in '0'..'9' })
    }

    private fun sampleItem(
        title: String,
        kindLabel: String,
        categoryBadges: List<String>,
        amountLines: List<DarkLedgerAmountLine>,
        hasUnclassified: Boolean = false,
    ): DarkLedgerEntryItem =
        DarkLedgerEntryItem(
            transactionId = TransactionId("tx-1"),
            statisticsAt = Instant.parse("2026-12-25T10:00:00Z"),
            occurredAt = Instant.parse("2026-12-25T10:00:00Z"),
            title = title,
            kindLabel = kindLabel,
            categoryBadges = categoryBadges,
            remainingBadgesText = null,
            hasUnclassified = hasUnclassified,
            amountLines = amountLines,
            amountAbsenceText = null,
            statisticsText = "2026-12-25 18:00",
            occurredText = "2026-12-25 18:00",
        )
}
