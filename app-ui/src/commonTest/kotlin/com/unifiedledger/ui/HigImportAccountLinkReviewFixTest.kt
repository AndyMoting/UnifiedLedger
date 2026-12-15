package com.unifiedledger.ui

import com.unifiedledger.application.ManageableAccountView
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.ui.hig.screens.HIG_IMPORT_ACCOUNT_LINK_NO_ASSET_ACCOUNTS
import com.unifiedledger.ui.hig.screens.HIG_IMPORT_ACCOUNT_LINK_UNLINKED_DEFAULT
import com.unifiedledger.ui.hig.screens.HIG_IMPORT_ACCOUNT_LINK_UNMAPPED
import com.unifiedledger.ui.hig.screens.higAccountLinkPickerNotice
import com.unifiedledger.ui.hig.screens.higAccountLinkShowsCreateAction
import com.unifiedledger.ui.hig.screens.higImportUnlinkedAccountChoices
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Review fixes for step 1 (account linking): the unlinked-row picker only offers active ASSET
 * accounts, and the required-row copy no longer claims the link can be deferred.
 */
class HigImportAccountLinkReviewFixTest {
    private val cny = CurrencyUnit("CNY", 2)

    private fun account(
        id: String,
        kind: AccountKind,
        active: Boolean = true,
    ): ManageableAccountView =
        ManageableAccountView(
            accountId = AccountId(id),
            name = id,
            kind = kind,
            currency = cny,
            active = active,
            balanceMinorUnits = null,
        )

    @Test
    fun unlinkedAccountChoicesKeepOnlyActiveAssets() {
        val accounts =
            listOf(
                account("asset-wallet", AccountKind.ASSET),
                account("liability-card", AccountKind.LIABILITY),
                account("asset-archived", AccountKind.ASSET, active = false),
            )

        val choices = higImportUnlinkedAccountChoices(accounts)

        assertEquals(listOf(AccountId("asset-wallet")), choices.map { it.accountId })
        assertEquals(listOf(AccountKind.ASSET), choices.map { it.kind }.distinct())
    }

    @Test
    fun requiredRowCopyDiffersFromOptionalUnlinkedDefault() {
        assertEquals("尚未关联", HIG_IMPORT_ACCOUNT_LINK_UNMAPPED)
        assertEquals("暂未关联（可稍后指定）", HIG_IMPORT_ACCOUNT_LINK_UNLINKED_DEFAULT)
        assertNotEquals(HIG_IMPORT_ACCOUNT_LINK_UNMAPPED, HIG_IMPORT_ACCOUNT_LINK_UNLINKED_DEFAULT)
    }

    @Test
    fun unlinkedPickerWithNoAssetAccountsShowsAccurateCopyAndHidesCreateAction() {
        assertEquals(
            HIG_IMPORT_ACCOUNT_LINK_NO_ASSET_ACCOUNTS,
            higAccountLinkPickerNotice(
                unlinked = true,
                hasChoices = false,
                catalogLoading = false,
                catalogLoadError = null,
            ),
        )
        assertNull(
            higAccountLinkPickerNotice(
                unlinked = true,
                hasChoices = true,
                catalogLoading = false,
                catalogLoadError = null,
            ),
        )
        assertFalse(higAccountLinkShowsCreateAction(pickingKey = null))
        assertTrue(higAccountLinkShowsCreateAction(pickingKey = "statement"))
    }
}
