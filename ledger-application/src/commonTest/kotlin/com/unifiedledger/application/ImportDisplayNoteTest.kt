package com.unifiedledger.application

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ImportDisplayNoteTest {
    @Test
    fun emptyBlankAndPlaceholderFieldsProduceNoNote() {
        assertNull(buildImportDisplayNote(null))
        assertNull(buildImportDisplayNote(ImportReadableFields()))
        assertNull(
            buildImportDisplayNote(
                ImportReadableFields(
                    counterpartyText = "   ",
                    itemText = "/",
                    remarkText = "-",
                    paymentMethodText = "某支付方式",
                    accountLinkKey = "某账户键",
                ),
            ),
        )
        assertNull(buildImportDisplayNote(ImportReadableFields(counterpartyText = "—", itemText = "\t\n")))
    }

    @Test
    fun segmentsKeepPriorityAndDeduplicateIdenticalValues() {
        assertEquals(
            "某商户 · 早餐 · 备注",
            buildImportDisplayNote(
                ImportReadableFields(
                    counterpartyText = "某商户",
                    itemText = "早餐",
                    remarkText = "备注",
                ),
            ),
        )
        assertEquals(
            "某商户 · 早餐",
            buildImportDisplayNote(
                ImportReadableFields(
                    counterpartyText = "某商户",
                    itemText = "某商户",
                    remarkText = "早餐",
                ),
            ),
        )
        assertEquals(
            "某商户",
            buildImportDisplayNote(
                ImportReadableFields(
                    counterpartyText = "某商户",
                    itemText = "某商户",
                    remarkText = "某商户",
                ),
            ),
        )
    }

    @Test
    fun whitespaceAndLineBreaksCollapseAndNonDisplayFieldsNeverAppear() {
        assertEquals(
            "某 商户 · 早 餐",
            buildImportDisplayNote(
                ImportReadableFields(
                    counterpartyText = "  某\n\t商户  ",
                    itemText = "早\r\n餐",
                    paymentMethodText = "某支付方式",
                    accountLinkKey = "某账户键",
                ),
            ),
        )
    }

    @Test
    fun truncationCountsCodePointsAndNeverSplitsASurrogatePair() {
        val prefix = "甲".repeat(IMPORT_DISPLAY_NOTE_MAX_CODE_POINTS - 1)
        val note = buildImportDisplayNote(ImportReadableFields(itemText = prefix + "😀" + "乙".repeat(20)))
        assertEquals(prefix + "😀", note)
        assertEquals(IMPORT_DISPLAY_NOTE_MAX_CODE_POINTS, note!!.codePointCountCompat())
    }

    private fun String.codePointCountCompat(): Int {
        var count = 0
        var index = 0
        while (index < length) {
            val current = this[index]
            val isHigh = current in '\uD800'..'\uDBFF'
            val isLowNext = index + 1 < length && this[index + 1] in '\uDC00'..'\uDFFF'
            index += if (isHigh && isLowNext) 2 else 1
            count++
        }
        return count
    }
}
