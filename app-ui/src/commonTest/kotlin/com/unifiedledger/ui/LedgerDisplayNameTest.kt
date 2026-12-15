package com.unifiedledger.ui

import com.unifiedledger.domain.LedgerId
import kotlin.test.Test
import kotlin.test.assertEquals

class LedgerDisplayNameTest {
    @Test
    fun theDefaultProductLedgerShowsMyLedger() {
        assertEquals("我的账本", ledgerDisplayName(LedgerId("ledger-local-test")))
        assertEquals("我的账本", ledgerDisplayName(LedgerId("default")))
        assertEquals("我的账本", ledgerDisplayName("ledger-local-test"))
    }

    @Test
    fun aCustomFriendlyNamePassesThrough() {
        assertEquals("家庭账本", ledgerDisplayName(LedgerId("家庭账本")))
        assertEquals("Household", ledgerDisplayName(LedgerId("Household")))
    }

    @Test
    fun technicalAndFixtureIdsShowTheLocalLedgerFallback() {
        assertEquals("本地账本", ledgerDisplayName(LedgerId("ledger-detail")))
        assertEquals("本地账本", ledgerDisplayName(LedgerId("preview-ledger")))
        assertEquals("本地账本", ledgerDisplayName(LedgerId("test-fixture-1")))
        assertEquals("本地账本", ledgerDisplayName(LedgerId("550e8400-e29b-41d4-a716-446655440000")))
        assertEquals("本地账本", ledgerDisplayName("   "))
    }
}
