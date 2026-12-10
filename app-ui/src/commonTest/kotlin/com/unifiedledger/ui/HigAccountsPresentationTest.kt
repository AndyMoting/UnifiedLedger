package com.unifiedledger.ui

import com.unifiedledger.application.AccountCurrencyBalance
import com.unifiedledger.application.ManageableAccountView
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.ui.hig.screens.HIG_ACCOUNTS_LENDING_ACCOUNT_SUBTITLE
import com.unifiedledger.ui.hig.screens.HIG_ACCOUNTS_LENDING_POSITION_SUBTITLE
import com.unifiedledger.ui.hig.screens.HIG_ACCOUNTS_MANAGEMENT_SUBTITLE
import com.unifiedledger.ui.hig.screens.HIG_ACCOUNTS_MANAGEMENT_TITLE
import com.unifiedledger.ui.hig.screens.HigAccountsGroup
import com.unifiedledger.ui.hig.screens.HigAccountsPresentation
import com.unifiedledger.ui.hig.screens.HigAccountsRowAction
import com.unifiedledger.ui.hig.screens.higAccountsPresentation
import com.unifiedledger.ui.hig.screens.higAccountsRowClick
import com.unifiedledger.ui.hig.screens.higNegatedMinorUnits
import com.unifiedledger.ui.theme.UiDesignFamily
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * G1/G7's accounts presentation projection (spec §10.2, §9.6, §9.9; D-S3-3-2, D-S3-3-3): the signed
 * three-value summary, the four groups in their frozen order, the lending placeholders, the management
 * entry's action, the mask adoption at the render point and the toolbar ＋'s one gate. Everything is
 * pure — no composition, no device.
 */
class HigAccountsPresentationTest {
    // ---- §10.2 item 3: the signed summary ----

    @Test
    fun theSummaryStatesNetWorthAssetsAndTheNegativeLiability() {
        val block = loaded().summaryBlocks.single()
        assertEquals("CNY", block.currencyCode)
        assertEquals("CNY 60.00", block.netWorthText)
        assertEquals("CNY 100.00", block.assetText)
        assertEquals("CNY -40.00", block.liabilityText)
    }

    @Test
    fun theSummaryIsOneBlockPerCurrencyAndNeverOneCombinedFigure() {
        val presentation =
            higAccountsPresentation(
                accounts = listOf(assetAccount()),
                balances = listOf(assetBalance(), AccountCurrencyBalance(assetId, usd, 100L, 100L)),
                masked = false,
                snapshotLoaded = true,
            )
        assertEquals(listOf("CNY", "USD"), presentation.summaryBlocks.map { block -> block.currencyCode })
    }

    // ---- §10.2 items 4–7: the four groups in order ----

    @Test
    fun theFourGroupsStayInTheFrozenOrder() {
        assertEquals(
            listOf(
                HigAccountsGroup.ASSETS,
                HigAccountsGroup.LIABILITIES,
                HigAccountsGroup.LENDING,
                HigAccountsGroup.MANAGEMENT,
            ),
            loaded().groups.map { group -> group.group },
        )
    }

    @Test
    fun theAssetAndLiabilityHeadersCarryTheirPerCurrencyTotals() {
        val groups = loaded().groups
        assertEquals("资产 · 1 个账户", groups[0].header)
        assertEquals("CNY 100.00", groups[0].totalText)
        assertEquals("负债 · 1 个账户", groups[1].header)
        // r1 P2-1: the group header follows the ROW口径 (the liability row states +40.00), so the total is
        // positive here — only the §10.2 summary card states 负债 as a negative.
        assertEquals("CNY 40.00", groups[1].totalText)
    }

    @Test
    fun theAccountRowsKeepTheExistingBalanceTextAndOpenTheAccountFlow() {
        val row = loaded().groups[0].rows.single()
        assertEquals("招商储蓄卡", row.title)
        assertEquals("资产", row.subtitle)
        assertEquals("CNY 100.00", row.value)
        assertEquals(HigAccountsRowAction.OPEN_ACCOUNT_FLOW, row.action)
        assertEquals(assetId, row.accountId)
        assertTrue(row.enabled)
    }

    @Test
    fun anInactiveAccountStatesTheExistingDisabledSuffix() {
        val presentation =
            higAccountsPresentation(
                accounts = listOf(assetAccount(active = false)),
                balances = listOf(assetBalance()),
                masked = false,
                snapshotLoaded = true,
            )
        val row = presentation.groups[0].rows.single()
        assertEquals("招商储蓄卡 已停用", row.title)
    }

    @Test
    fun theLendingGroupCarriesNoTotalAndKeepsTheExistingPlaceholders() {
        val lending = loaded().groups[2]
        assertEquals("借贷", lending.header)
        assertNull(lending.totalText)
        assertEquals(2, lending.rows.size)
        assertTrue(lending.rows.none { row -> row.enabled })
        assertEquals(listOf(HigAccountsRowAction.NONE, HigAccountsRowAction.NONE), lending.rows.map { row -> row.action })
        assertEquals(HIG_ACCOUNTS_LENDING_POSITION_SUBTITLE, lending.rows[0].subtitle)
        assertEquals(HIG_ACCOUNTS_LENDING_ACCOUNT_SUBTITLE, lending.rows[1].subtitle)
    }

    @Test
    fun theManagementRowOpensTheExistingManagementSurface() {
        val management = loaded().groups[3]
        assertEquals("管理", management.header)
        assertNull(management.totalText)
        val row = management.rows.single()
        assertEquals(HIG_ACCOUNTS_MANAGEMENT_TITLE, row.title)
        assertEquals(HIG_ACCOUNTS_MANAGEMENT_SUBTITLE, row.subtitle)
        assertEquals(HigAccountsRowAction.OPEN_MANAGEMENT, row.action)
        assertTrue(row.enabled)
    }

    // ---- D-S3-3-7: the mask at the one render point ----

    @Test
    fun everyAmountIsMaskedAtTheRenderPoint() {
        val presentation =
            higAccountsPresentation(
                accounts = listOf(assetAccount(), liabilityAccount()),
                balances = listOf(assetBalance(), liabilityBalance()),
                masked = true,
                snapshotLoaded = true,
            )
        val block = presentation.summaryBlocks.single()
        assertEquals("CNY ••••", block.netWorthText)
        assertEquals("CNY ••••", block.assetText)
        assertEquals("CNY -••••", block.liabilityText)
        assertEquals("CNY ••••", presentation.groups[0].totalText)
        assertEquals("CNY ••••", presentation.groups[1].totalText)
        val assetRow = presentation.groups[0].rows.single()
        assertEquals("CNY ••••", assetRow.value)
    }

    // ---- r1 P1-1: the HIG first screen owns the tab only while the management route is closed ----

    @Test
    fun theHigAccountsSurfaceYieldsToTheManagementRoute() {
        assertTrue(higAccountsSurfaceActive(UiDesignFamily.HIG, catalogManagementSurface = false))
        // The 「管理」 row's OpenCatalogManagement sets the flag; the P8 body (the management surface)
        // must then own the composition, otherwise the row is a no-op.
        assertFalse(higAccountsSurfaceActive(UiDesignFamily.HIG, catalogManagementSurface = true))
        assertFalse(higAccountsSurfaceActive(UiDesignFamily.P8, catalogManagementSurface = false))
        assertFalse(higAccountsSurfaceActive(UiDesignFamily.P8, catalogManagementSurface = true))
    }

    // ---- the row action resolver (management event / account flow / inert) ----

    @Test
    fun theManagementRowResolvesToTheExistingManagementEvent() {
        val row = loaded().groups[3].rows.single()
        var management = 0
        val click =
            higAccountsRowClick(
                row = row,
                onOpenManagement = { management++ },
                onOpenAccountFlow = null,
                sampleListScroll = null,
            )
        requireNotNull(click)
        click()
        assertEquals(1, management)
    }

    @Test
    fun anAccountRowSamplesTheScrollThenOpensTheFlow() {
        val row = loaded().groups[0].rows.single()
        val events = ArrayList<String>()
        val click =
            higAccountsRowClick(
                row = row,
                onOpenManagement = {},
                onOpenAccountFlow = { accountId -> events.add("open:${accountId.value}") },
                sampleListScroll = {
                    events.add("sample")
                    null
                },
            )
        requireNotNull(click)
        click()
        assertEquals(listOf("sample", "open:asset-bank"), events)
    }

    @Test
    fun anInertRowAndAnUnwiredFlowBothResolveToNoClick() {
        val lendingRow = loaded().groups[2].rows.first()
        assertNull(
            higAccountsRowClick(
                row = lendingRow,
                onOpenManagement = {},
                onOpenAccountFlow = { _ -> },
                sampleListScroll = null,
            ),
        )
        val accountRow = loaded().groups[0].rows.single()
        assertNull(
            higAccountsRowClick(
                row = accountRow,
                onOpenManagement = {},
                onOpenAccountFlow = null,
                sampleListScroll = null,
            ),
        )
    }

    // ---- the two empty states ----

    @Test
    fun anUnloadedSnapshotStatesTheLoadingShape() {
        val presentation = higAccountsPresentation(emptyList(), emptyList(), masked = false, snapshotLoaded = false)
        assertTrue(presentation.showsLoading)
        assertFalse(presentation.showsEmptyAccounts)
        assertTrue(presentation.summaryBlocks.isEmpty())
    }

    @Test
    fun aLoadedButEmptyCatalogStatesTheExistingEmptyLineAndKeepsTheGroups() {
        val presentation = higAccountsPresentation(emptyList(), emptyList(), masked = false, snapshotLoaded = true)
        assertFalse(presentation.showsLoading)
        assertTrue(presentation.showsEmptyAccounts)
        assertEquals(4, presentation.groups.size)
        assertEquals("资产 · 0 个账户", presentation.groups[0].header)
    }

    // ---- D-S3-3-3: the toolbar ＋'s one gate ----

    @Test
    fun theAccountAddActionExistsOnTheAccountsTabOnly() {
        val action: () -> Unit = {}
        assertSame(action, higShellAddAccountAction(P503Tab.ACCOUNTS, action))
        assertNull(higShellAddAccountAction(P503Tab.HOME, action))
        assertNull(higShellAddAccountAction(P503Tab.ANALYSIS, action))
        assertNull(higShellAddAccountAction(null, action))
        assertNull(higShellAddAccountAction(P503Tab.ACCOUNTS, null))
    }

    @Test
    fun theNegationKeepsTheMinimumMagnitude() {
        assertEquals(-40L, higNegatedMinorUnits(40L))
        assertEquals(0L, higNegatedMinorUnits(0L))
        assertEquals(Long.MAX_VALUE, higNegatedMinorUnits(Long.MIN_VALUE))
    }

    // ---- fixtures ----

    private fun loaded(): HigAccountsPresentation =
        higAccountsPresentation(
            accounts = listOf(assetAccount(), liabilityAccount()),
            balances = listOf(assetBalance(), liabilityBalance()),
            masked = false,
            snapshotLoaded = true,
        )

    private fun assetAccount(active: Boolean = true): ManageableAccountView =
        ManageableAccountView(
            accountId = assetId,
            name = "招商储蓄卡",
            kind = AccountKind.ASSET,
            currency = cny,
            active = active,
            balanceMinorUnits = 10000L,
        )

    private fun liabilityAccount(): ManageableAccountView =
        ManageableAccountView(
            accountId = liabilityId,
            name = "信用卡",
            kind = AccountKind.LIABILITY,
            currency = cny,
            active = true,
            balanceMinorUnits = 4000L,
        )

    private fun assetBalance(): AccountCurrencyBalance = AccountCurrencyBalance(assetId, cny, 10000L, 10000L)

    private fun liabilityBalance(): AccountCurrencyBalance = AccountCurrencyBalance(liabilityId, cny, 4000L, 4000L)

    private companion object {
        val cny: CurrencyUnit = CurrencyUnit("CNY", 2)
        val usd: CurrencyUnit = CurrencyUnit("USD", 2)
        val assetId: AccountId = AccountId("asset-bank")
        val liabilityId: AccountId = AccountId("liability-card")
    }
}
