package com.unifiedledger.ui

import com.unifiedledger.ui.shell.darkMonthPickerLabel
import com.unifiedledger.ui.shell.darkMonthPickerMonths
import com.unifiedledger.ui.shell.darkMonthPickerSelect
import com.unifiedledger.ui.shell.darkMonthPickerShowsDropdownAffordance
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DarkLedgerMonthPickerTest {
    @Test
    fun monthPickerLabelContainsNoChevronOrMiddleDotGlyphArtifacts() {
        val months = (1..12).map { monthNumber -> YearMonth(2026, monthNumber) }
        months.forEach { month ->
            val label = darkMonthPickerLabel(month)
            assertEquals("${month.year}年${month.month.ordinal + 1}月", label)
            assertFalse(label.contains("▾"), "month picker label must not contain chevron glyph: $label")
            assertFalse(label.contains("▸"), "month picker label must not contain chevron glyph: $label")
            assertFalse(label.contains("·"), "month picker label must not contain isolated dot glyph: $label")
        }
    }

    @Test
    fun dropdownAffordanceShowsOnlyWhenMonthIsPickable() {
        assertTrue(darkMonthPickerShowsDropdownAffordance(canPickMonth = true))
        assertFalse(darkMonthPickerShowsDropdownAffordance(canPickMonth = false))
    }

    @Test
    fun monthPickerOrdersNewestFirstAndSelectsBeforeDismissing() {
        val selectable = listOf(YearMonth(2026, 10), YearMonth(2026, 11), YearMonth(2026, 12))
        assertEquals(
            listOf(YearMonth(2026, 12), YearMonth(2026, 11), YearMonth(2026, 10)),
            darkMonthPickerMonths(selectable),
        )
        val events = mutableListOf<String>()
        darkMonthPickerSelect(
            picked = YearMonth(2026, 12),
            onSelectMonth = { picked -> events += "select:${darkMonthPickerLabel(picked)}" },
            onDismiss = { events += "dismiss" },
        )
        assertEquals(listOf("select:2026年12月", "dismiss"), events)
    }
}
