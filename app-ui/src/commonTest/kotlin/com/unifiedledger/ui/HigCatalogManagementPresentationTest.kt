package com.unifiedledger.ui

import com.unifiedledger.domain.CategoryKind
import com.unifiedledger.ui.hig.screens.HIG_CATALOG_EMPTY_EXPENSE_CATEGORIES
import com.unifiedledger.ui.hig.screens.HIG_CATALOG_EMPTY_INCOME_CATEGORIES
import com.unifiedledger.ui.hig.screens.higCatalogEmptyCategoriesText
import kotlin.test.Test
import kotlin.test.assertEquals

/** The management page's per-kind empty category lines (used only under a loaded catalog). */
class HigCatalogManagementPresentationTest {
    @Test
    fun eachCategoryKindHasItsOwnEmptyLine() {
        assertEquals(HIG_CATALOG_EMPTY_EXPENSE_CATEGORIES, higCatalogEmptyCategoriesText(CategoryKind.EXPENSE))
        assertEquals(HIG_CATALOG_EMPTY_INCOME_CATEGORIES, higCatalogEmptyCategoriesText(CategoryKind.INCOME))
        assertEquals("还没有支出分类。", higCatalogEmptyCategoriesText(CategoryKind.EXPENSE))
        assertEquals("还没有收入分类。", higCatalogEmptyCategoriesText(CategoryKind.INCOME))
    }
}
