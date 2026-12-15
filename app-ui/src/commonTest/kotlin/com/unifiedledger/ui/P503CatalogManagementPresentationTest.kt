package com.unifiedledger.ui

import com.unifiedledger.domain.LedgerId
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Ledger-identity short-patch copy tests (D-146 entry 12, DECISIONS_ARCHIVE.md): the catalog
 * management screen must present the active ledger identity read-only (same 账本： copy family
 * as the home tab, P503OverviewScreen). The full multi-ledger selector (picker port / use case /
 * lastActiveLedgerId persistence) stays a P7-05+ future batch; this patch only makes the current
 * ledger identifiable on this screen.
 *
 * 2026-12-11 界面修订：the disabled 切换账本 placeholder trigger and its 「（多账本未启用）」 suffix are
 * no longer asserted here because the HIG page stopped painting them — D-375 第 13 条
 * （说明性词语不进应用；未接线的功能入口整行不显示）retired the honest-but-placeholder entry, and an
 * unimplemented feature keeps no row at all. The copy constants themselves stay in
 * `P503CatalogManagementScreen.kt` because the P8 family — which this batch does not touch — still
 * renders that row and its assertions live with it.
 */
class P503CatalogManagementPresentationTest {
    // ---- ledger identity line (read-only current-ledger disclosure) ----

    @Test
    fun ledgerIdentityLineFollowsTheHomeTabCopyFamily() {
        assertEquals("账本：我的账本", catalogLedgerIdentityText(LedgerId("ledger-local-test")))
    }

    @Test
    fun ledgerIdentityLineUsesTheFriendlyLedgerDisplayName() {
        assertEquals("账本：本地账本", catalogLedgerIdentityText(LedgerId("second-ledger")))
        assertEquals("账本：家庭账本", catalogLedgerIdentityText(LedgerId("家庭账本")))
    }

    // ---- the retired 切换账本 placeholder (D-375 第 13 条) ----
    //
    // The two assertions of the honest disabled switch trigger and of its announced
    // 「切换账本（未启用）」 label were removed with the row they described: the HIG management page
    // paints only the read-only 账本： line now, so asserting a trigger no HIG composition renders
    // would pin copy the product no longer shows. D-375 第 13 条 is the decision that retires it
    // (未实现的入口整行不显示), and the P8 body's own render is out of this batch's scope.

    // ---- accessibility labels (C04 style: every new element carries one) ----

    @Test
    fun ledgerIdentityAccessibilityLabelAnnouncesTheCurrentLedger() {
        assertEquals("当前账本：我的账本", catalogLedgerIdentityContentDescription(LedgerId("ledger-local-test")))
    }
}
