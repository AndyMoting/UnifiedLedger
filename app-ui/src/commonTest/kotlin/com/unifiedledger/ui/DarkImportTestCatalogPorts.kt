package com.unifiedledger.ui

import com.unifiedledger.application.ImportAccountLinkWritePort
import com.unifiedledger.application.ImportFallbackCategories
import com.unifiedledger.application.ImportFallbackCategoryPort
import com.unifiedledger.application.ImportMerchantMemoryPort
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CategoryKind
import com.unifiedledger.domain.LedgerId

internal class FakeAccountLinkWrite : ImportAccountLinkWritePort {
    val saved = mutableListOf<Pair<String, Map<String, AccountId>>>()
    var events: MutableList<String>? = null

    override fun saveAccountMappings(
        ledgerId: LedgerId,
        formatId: String,
        mappings: Map<String, AccountId>,
        updatedAt: String,
    ) {
        events?.add("save")
        saved += formatId to mappings
    }
}

internal class FakeMerchantMemory : ImportMerchantMemoryPort {
    var categories: Map<String, CategoryId> = emptyMap()
    val saved = mutableListOf<Pair<String, Map<String, CategoryId>>>()

    override fun loadMerchantCategories(
        ledgerId: LedgerId,
        formatId: String,
    ): Map<String, CategoryId> = categories

    override fun saveMerchantCategories(
        ledgerId: LedgerId,
        formatId: String,
        mappings: Map<String, CategoryId>,
        updatedAt: String,
    ) {
        saved += formatId to mappings
    }
}

internal class FakeFallbackPort : ImportFallbackCategoryPort {
    data class Request(
        val expenseOther: Boolean,
        val incomeOther: Boolean,
        val redPacketExpense: Boolean,
        val redPacketIncome: Boolean,
    )

    val requests = mutableListOf<Request>()
    var result = ImportFallbackCategories()
    val ensureFallbackCalls = mutableListOf<Pair<CategoryKind, String>>()
    var fallbackByName: Map<String, CategoryId> = emptyMap()

    override fun ensureFallbackCategory(
        ledgerId: LedgerId,
        kind: CategoryKind,
        name: String,
    ): CategoryId? {
        ensureFallbackCalls += kind to name
        return fallbackByName[name]
    }

    override fun ensureStandardFallbacks(
        ledgerId: LedgerId,
        needExpenseOther: Boolean,
        needIncomeOther: Boolean,
        needRedPacketExpense: Boolean,
        needRedPacketIncome: Boolean,
    ): ImportFallbackCategories {
        requests += Request(needExpenseOther, needIncomeOther, needRedPacketExpense, needRedPacketIncome)
        return result
    }
}
