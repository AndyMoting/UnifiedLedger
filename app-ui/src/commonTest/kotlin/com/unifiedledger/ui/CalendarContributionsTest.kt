package com.unifiedledger.ui

import com.unifiedledger.application.LedgerEntryRow
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.Posting
import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.ui.shell.DarkCalendarContributionKind
import com.unifiedledger.ui.shell.DarkCalendarContributionProjection
import com.unifiedledger.ui.shell.calendarEntryContributionText
import com.unifiedledger.ui.shell.calendarEntryLineAmountColor
import com.unifiedledger.ui.shell.calendarEntryLineLabel
import com.unifiedledger.ui.shell.darkCalendarEntryItem
import com.unifiedledger.ui.shell.darkCalendarOrdinaryContributions
import com.unifiedledger.ui.theme.LedgerAmountKind
import com.unifiedledger.ui.theme.darkLedgerColors
import com.unifiedledger.ui.theme.lightLedgerColors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class CalendarContributionsTest {
    @Test
    fun expenseAndIncomeLegsProduceOrdinaryContributionsWhileTransfersOnlyKeepFunding() {
        val catalog = calendarCatalogFor()
        val expense = darkInsightsExpenseRow("tx-expense", darkInsightsReadInstant, 2_500L)
        val expenseProjection = assertIs<DarkCalendarContributionProjection.Ready>(darkCalendarOrdinaryContributions(expense, catalog))
        assertEquals(1, expenseProjection.lines.size)
        assertEquals(DarkCalendarContributionKind.NET_EXPENSE, expenseProjection.lines.single().kind)
        assertEquals(2_500L, expenseProjection.lines.single().minorUnits)

        val income =
            LedgerEntryRow(
                transactionId = TransactionId("tx-income"),
                currentVersionId = TransactionVersionId("v-tx-income"),
                kind = TransactionKind.INCOME,
                occurredAt = darkInsightsReadInstant,
                statisticsAt = darkInsightsReadInstant,
                note = "工资",
                postings =
                    listOf(
                        Posting(
                            id = PostingId("p-income"),
                            accountId = calendarIncomeCnyId,
                            amount = Money.ofMinor(-200_000L, darkInsightsCny),
                        ),
                        Posting(
                            id = PostingId("p-asset"),
                            accountId = darkInsightsAssetCnyId,
                            amount = Money.ofMinor(200_000L, darkInsightsCny),
                        ),
                    ),
            )
        val incomeProjection = assertIs<DarkCalendarContributionProjection.Ready>(darkCalendarOrdinaryContributions(income, catalog))
        assertEquals(DarkCalendarContributionKind.ORDINARY_INCOME, incomeProjection.lines.single().kind)
        assertEquals(200_000L, incomeProjection.lines.single().minorUnits)

        val transfer =
            income.copy(
                transactionId = TransactionId("tx-transfer"),
                currentVersionId = TransactionVersionId("v-tx-transfer"),
                kind = TransactionKind.ACCOUNT_TRANSFER,
                postings =
                    listOf(
                        Posting(
                            id = PostingId("p-asset-a"),
                            accountId = darkInsightsAssetCnyId,
                            amount = Money.ofMinor(-100_000L, darkInsightsCny),
                        ),
                    ),
            )
        val transferProjection = assertIs<DarkCalendarContributionProjection.Ready>(darkCalendarOrdinaryContributions(transfer, catalog))
        assertTrue(transferProjection.lines.isEmpty())
    }

    @Test
    fun calendarEntryKeepsContributionsPrimaryAndFundingSecondary() {
        val catalog = calendarCatalogFor()
        val row = darkInsightsExpenseRow("tx-expense", darkInsightsReadInstant, 2_500L)
        val item = darkCalendarEntryItem(row, snapshot = null, catalog = catalog)
        assertEquals(listOf("净支出"), item.contributionLines.map { line -> line.accountName })
        assertEquals(2_500L, item.contributionLines.single().minorUnits)
        assertEquals(null, item.contributionAbsenceText)
        assertTrue(item.amountLines.isNotEmpty())
    }

    @Test
    fun transferFeeKeepsExpenseContributionIdentityAndInkColourWhilePrincipalStaysSlate() {
        val catalog = calendarCatalogFor()
        val transfer =
            LedgerEntryRow(
                transactionId = TransactionId("tx-transfer-fee"),
                currentVersionId = TransactionVersionId("v-tx-transfer-fee"),
                kind = TransactionKind.ACCOUNT_TRANSFER,
                occurredAt = darkInsightsReadInstant,
                statisticsAt = darkInsightsReadInstant,
                note = "转账",
                postings =
                    listOf(
                        Posting(
                            id = PostingId("p-out"),
                            accountId = darkInsightsAssetCnyId,
                            amount = Money.ofMinor(-10_200L, darkInsightsCny),
                        ),
                        Posting(
                            id = PostingId("p-in"),
                            accountId = calendarAssetBCnyId,
                            amount = Money.ofMinor(10_000L, darkInsightsCny),
                        ),
                        Posting(
                            id = PostingId("p-fee"),
                            accountId = darkInsightsExpenseCnyId,
                            amount = Money.ofMinor(200L, darkInsightsCny),
                        ),
                    ),
            )
        val item = darkCalendarEntryItem(transfer, snapshot = null, catalog = catalog)
        val fee = item.contributionLines.single()
        assertEquals(DarkCalendarContributionKind.NET_EXPENSE, fee.contributionKind)
        assertEquals(LedgerAmountKind.Expense, fee.amountKind)
        assertEquals("净支出", calendarEntryLineLabel(fee))
        val visibleText = calendarEntryContributionText(fee, privacyHidden = false)
        assertTrue(visibleText.contains("净支出"), "visible contribution label missing: $visibleText")
        assertTrue(visibleText.contains("+2.00 CNY"), "visible contribution amount missing: $visibleText")
        val hiddenText = calendarEntryContributionText(fee, privacyHidden = true)
        assertFalse(hiddenText.contains("净支出"), "privacy must not expose the contribution label")
        assertFalse(hiddenText.any { character -> character.isDigit() })
        assertEquals(2, item.amountLines.size)
        assertTrue(item.amountLines.all { line -> line.amountKind == LedgerAmountKind.Transfer })

        for ((themeName, colors) in listOf("light" to lightLedgerColors(), "dark" to darkLedgerColors())) {
            assertEquals(
                colors.ink,
                calendarEntryLineAmountColor(colors, item, fee),
                "$themeName transfer fee must use the expense ink colour",
            )
            assertNotEquals(
                colors.transfer,
                calendarEntryLineAmountColor(colors, item, fee),
                "$themeName transfer fee must not inherit the transfer slate colour",
            )
            for (principal in item.amountLines) {
                assertEquals(
                    colors.transfer,
                    calendarEntryLineAmountColor(colors, item, principal),
                    "$themeName transfer principal stays slate",
                )
            }
        }
    }

    @Test
    fun incomeContributionKeepsTypedIdentitySageColourAndVisibleLabel() {
        val catalog = calendarCatalogFor()
        val income =
            LedgerEntryRow(
                transactionId = TransactionId("tx-income"),
                currentVersionId = TransactionVersionId("v-tx-income"),
                kind = TransactionKind.INCOME,
                occurredAt = darkInsightsReadInstant,
                statisticsAt = darkInsightsReadInstant,
                note = "工资",
                postings =
                    listOf(
                        Posting(
                            id = PostingId("p-income"),
                            accountId = calendarIncomeCnyId,
                            amount = Money.ofMinor(-2_000L, darkInsightsCny),
                        ),
                        Posting(
                            id = PostingId("p-asset"),
                            accountId = darkInsightsAssetCnyId,
                            amount = Money.ofMinor(2_000L, darkInsightsCny),
                        ),
                    ),
            )
        val item = darkCalendarEntryItem(income, snapshot = null, catalog = catalog)
        val contribution = item.contributionLines.single()
        assertEquals(DarkCalendarContributionKind.ORDINARY_INCOME, contribution.contributionKind)
        assertEquals(LedgerAmountKind.Income, contribution.amountKind)
        assertTrue(calendarEntryContributionText(contribution, privacyHidden = false).contains("普通收入"))
        for (colors in listOf(lightLedgerColors(), darkLedgerColors())) {
            assertEquals(colors.green, calendarEntryLineAmountColor(colors, item, contribution))
        }
    }

    @Test
    fun missingCatalogAndOverflowAreTypedAbsences() {
        val row = darkInsightsExpenseRow("tx-expense", darkInsightsReadInstant, 2_500L)
        assertEquals(DarkCalendarContributionProjection.NotLoaded, darkCalendarOrdinaryContributions(row, catalog = null))
        val unknownAccountRow =
            row.copy(
                postings =
                    listOf(
                        Posting(
                            id = PostingId("p-missing"),
                            accountId = com.unifiedledger.domain.AccountId("missing-account"),
                            amount = Money.ofMinor(1L, darkInsightsCny),
                        ),
                    ),
            )
        assertEquals(DarkCalendarContributionProjection.Failed, darkCalendarOrdinaryContributions(unknownAccountRow, calendarCatalogFor()))
        val overflowRow =
            row.copy(
                postings =
                    listOf(
                        Posting(
                            id = PostingId("p-one"),
                            accountId = darkInsightsExpenseCnyId,
                            amount = Money.ofMinor(Long.MAX_VALUE, darkInsightsCny),
                        ),
                        Posting(
                            id = PostingId("p-two"),
                            accountId = darkInsightsExpenseCnyId,
                            amount = Money.ofMinor(1L, darkInsightsCny),
                        ),
                    ),
            )
        assertEquals(DarkCalendarContributionProjection.Overflow, darkCalendarOrdinaryContributions(overflowRow, calendarCatalogFor()))
    }
}
