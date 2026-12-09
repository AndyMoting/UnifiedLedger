package com.unifiedledger.ui.theme

import androidx.compose.ui.graphics.Color
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * S1 category-slot vectors (spec §4.3, D-374 决定 7): one stable `CategoryId` always picks the same
 * slot, built-in categories keep their semantic slot, an empty id or a non-positive slot count fails
 * closed, and the hash spreads ids instead of collapsing them onto one slot.
 *
 * The index is a 0-based position in `UiTokens.categorySlots`; §4.3 numbers its slots from 1, so the
 * table's 槽 2 (餐饮) is index 1 and the colour assertion below is what keeps the two numberings from
 * drifting apart.
 */
class HigCategorySlotTest {
    @Test
    fun theSameIdAlwaysPicksTheSameSlot() {
        val ids =
            listOf(
                "expense-category-food",
                "expense-category-rent",
                "expense-category-subscription",
                "custom-category-x",
                "分类-测试",
            )
        ids.forEach { id ->
            val slot = categorySlot(id)
            repeat(10) { assertEquals(slot, categorySlot(id)) }
            // Independent of the slot count's multiplicity: the same id keeps its quotient.
            assertEquals(slot, categorySlot(id, slotCount = 8))
        }
    }

    @Test
    fun everySlotStaysInsideTheEightSlotRange() {
        (0 until 1_000).forEach { index ->
            val slot = categorySlot("bulk-category-$index")
            assertTrue(slot in 0..7, "slot $slot outside 0..7 for bulk-category-$index")
        }
        assertEquals(0, categorySlot("any", slotCount = 1))
        assertTrue((0 until 200).all { categorySlot("narrow-$it", slotCount = 4) in 0..3 })
    }

    @Test
    fun theBuiltInFoodCategoriesKeepTheEatingSlot() {
        val foodSlot = categorySlot("expense-category-food")
        assertEquals(foodSlot, categorySlot("expense-category-breakfast"))
        // §4.3 槽 2 = 餐饮 → 0-based index 1, i.e. the orange entry of the eight-slot palette.
        assertEquals(1, foodSlot)
        assertEquals(Color(0xFFFF8D28), higTokens(dark = false).categorySlots[foodSlot])
        assertEquals(Color(0xFFFF9230), higTokens(dark = true).categorySlots[foodSlot])
    }

    @Test
    fun anEmptyIdFailsClosed() {
        assertFailsWith<IllegalArgumentException> { categorySlot("") }
    }

    @Test
    fun aNonPositiveSlotCountFailsClosed() {
        assertFailsWith<IllegalArgumentException> { categorySlot("expense-category-food", slotCount = 0) }
        assertFailsWith<IllegalArgumentException> { categorySlot("custom-category-x", slotCount = -1) }
    }

    @Test
    fun theHashSpreadsIdsInsteadOfCollapsingThemOntoOneSlot() {
        val random = Random(seed = 20261209)
        val slots =
            (0 until 1_000)
                .map { index ->
                    val suffix = random.nextInt(from = 0, until = 1_000_000)
                    categorySlot("fuzz-category-$index-$suffix")
                }.toSet()
        assertTrue(slots.size > 1, "the 1000 generated ids all landed on the same slot")
        assertTrue(slots.all { it in 0..7 })
        // A sanity bound, not a statistical claim: a real spread covers most of the eight slots.
        assertTrue(slots.size >= 4, "the generated ids covered only $slots")
    }
}
