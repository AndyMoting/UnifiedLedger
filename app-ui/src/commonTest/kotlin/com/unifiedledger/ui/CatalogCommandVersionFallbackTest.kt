package com.unifiedledger.ui

import com.unifiedledger.application.LedgerCurrentState
import com.unifiedledger.application.ParseManualExpenseAmount
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * The catalog-command version resolution: the reducer's overview snapshot wins, and the cached
 * display snapshot is the fallback. The fallback is what makes 「创建」 work when the import
 * surface was opened from the drawer without a `SelectTab` (the overview snapshot can still be
 * null while the rendered account list already carries its version).
 *
 * The unavailable-command transitions mirror [P503UiEvent.CatalogCommandCompleted]: the form
 * closes so the page-level notice is visible, and the message distinguishes "not ready yet" from
 * the post-command "the command landed but the new catalog could not be read".
 */
class CatalogCommandVersionFallbackTest {
    private val reducer = P503ReducerImpl(ParseManualExpenseAmount(), CurrencyUnit("CNY", 2))

    private fun overview(dialog: CatalogDialog = CatalogDialog.None): P503AppState.OverviewEmpty =
        P503AppState.OverviewEmpty(
            state =
                LedgerCurrentState(
                    LedgerId("ledger-local-test"),
                    transactions = emptyList(),
                    balances = emptyList(),
                ),
            selectedTab = P503Tab.ACCOUNTS,
            catalogDialog = dialog,
        )

    @Test
    fun theStateVersionWinsWhenBothAreKnown() {
        assertEquals(7L, resolveCatalogCommandVersion(stateVersion = 7L, cachedVersion = 3L))
    }

    @Test
    fun theCachedVersionIsTheFallbackWhenTheStateHasNone() {
        assertEquals(3L, resolveCatalogCommandVersion(stateVersion = null, cachedVersion = 3L))
    }

    @Test
    fun noVersionIsReportedWhenNeitherSideHasOne() {
        assertNull(resolveCatalogCommandVersion(stateVersion = null, cachedVersion = null))
    }

    @Test
    fun theDefaultUnavailableCommandClosesTheFormAndWritesTheNotReadyNotice() {
        val reduced =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    overview(CatalogDialog.CreateAccount(nameText = "日常账户")),
                    P503UiEvent.CatalogCommandUnavailable(),
                ),
            )
        val notice = assertNotNull(reduced.catalogNotice)

        assertEquals(CatalogDialog.None, reduced.catalogDialog)
        assertTrue(notice.error)
        assertEquals(DEFAULT_CATALOG_UNAVAILABLE_MESSAGE, notice.message)
    }

    @Test
    fun thePostCommandReadFailureKeepsItsOwnHonestMessage() {
        val message = "操作已提交，但目录读取失败，请返回或刷新后核对"
        val reduced =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    overview(CatalogDialog.CreateAccount(nameText = "日常账户")),
                    P503UiEvent.CatalogCommandUnavailable(message),
                ),
            )
        val notice = assertNotNull(reduced.catalogNotice)

        assertEquals(CatalogDialog.None, reduced.catalogDialog)
        assertTrue(notice.error)
        assertEquals(message, notice.message)
    }

    @Test
    fun theUnavailableCommandIsAbsorbedOutsideTheOverview() {
        val ready = P503AppState.Ready()

        assertSame(ready, reducer.reduce(ready, P503UiEvent.CatalogCommandUnavailable()))
    }
}
