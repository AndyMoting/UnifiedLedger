package com.unifiedledger.ui

import com.unifiedledger.ui.shell.DarkExpressionDraft
import com.unifiedledger.ui.shell.DarkExpressionKey
import com.unifiedledger.ui.shell.DarkMathEdit
import com.unifiedledger.ui.shell.applyMathSelectionEdit
import com.unifiedledger.ui.shell.darkDisplayExpression
import com.unifiedledger.ui.shell.darkExpressionIsIncomplete
import com.unifiedledger.ui.shell.normalizeMathInput
import com.unifiedledger.ui.shell.normalizedMathCursorIndex
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DarkMathInputTest {
    @Test
    fun multiplicationSymbolsFoldToAsterisk() {
        assertEquals("12*3", normalizeMathInput("12×3"))
        assertEquals("12*3", normalizeMathInput("12x3"))
        assertEquals("12*3", normalizeMathInput("12X3"))
        assertEquals("2*(3+4)", normalizeMathInput("2x（3+4）"))
    }

    @Test
    fun divisionSymbolFoldsToSlash() {
        assertEquals("10/4", normalizeMathInput("10÷4"))
        assertEquals("1/2+3/4", normalizeMathInput("1÷2+3÷4"))
    }

    @Test
    fun minusVariantsFoldToAsciiHyphen() {
        assertEquals("128-20", normalizeMathInput("128−20"))
        assertEquals("128-20", normalizeMathInput("128–20"))
        assertEquals("1-2-3", normalizeMathInput("1−2–3"))
    }

    @Test
    fun fullWidthParenthesesFoldToAscii() {
        assertEquals("(12+3)*2", normalizeMathInput("（12+3）×2"))
        assertEquals("((1))", normalizeMathInput("（（1））"))
    }

    @Test
    fun spacesAndThousandsCommasAreStripped() {
        assertEquals("12+3", normalizeMathInput(" 12 + 3 "))
        assertEquals("1234.56", normalizeMathInput("1,234.56"))
        assertEquals("1234.56", normalizeMathInput("1，234.56"))
        assertEquals("12+3", normalizeMathInput("12\t+\n3"))
        assertEquals("12+3", normalizeMathInput("12\u00A0+\u30003"))
    }

    @Test
    fun allowedAlphabetIsPreservedVerbatim() {
        assertEquals("0123456789.+-*/()", normalizeMathInput("0123456789.+-*/()"))
        assertEquals("", normalizeMathInput(""))
        assertEquals("", normalizeMathInput("   "))
    }

    @Test
    fun invalidCharactersRejectTheWholeInput() {
        assertNull(normalizeMathInput("1a+2"))
        assertNull(normalizeMathInput("1+2="))
        assertNull(normalizeMathInput("abc"))
        assertNull(normalizeMathInput("１２+１"))
        assertNull(normalizeMathInput("12$3"))
        assertNull(normalizeMathInput("12\u00003"))
    }

    @Test
    fun maxLengthCapsNormalizedLengthOnly() {
        val sixtyFour = "1".repeat(64)
        assertEquals(sixtyFour, normalizeMathInput(sixtyFour))
        assertNull(normalizeMathInput("1".repeat(65)))
        assertEquals("123", normalizeMathInput("1 2 3", maxLength = 3))
        assertNull(normalizeMathInput("1 2 3 4", maxLength = 3))
        assertNull(normalizeMathInput("12", maxLength = 1))
        assertEquals("", normalizeMathInput("   ", maxLength = 0))
        assertNull(normalizeMathInput("1", maxLength = 0))
        assertNull(normalizeMathInput("1", maxLength = -1))
    }

    @Test
    fun selectionEditInsertsAtCursor() {
        assertEquals(
            DarkMathEdit(text = "12*3", cursor = 3),
            applyMathSelectionEdit(current = "123", selectionStart = 2, selectionEnd = 2, replacement = "×"),
        )
    }

    @Test
    fun selectionEditReplacesSelectedRangeAndNormalizesReplacement() {
        assertEquals(
            DarkMathEdit(text = "15+3", cursor = 2),
            applyMathSelectionEdit(current = "12+3", selectionStart = 1, selectionEnd = 2, replacement = " 5 "),
        )
    }

    @Test
    fun selectionEditAcceptsReversedAndOutOfRangeBounds() {
        assertEquals(
            DarkMathEdit(text = "3", cursor = 0),
            applyMathSelectionEdit(current = "123", selectionStart = 2, selectionEnd = 0, replacement = ""),
        )
        assertEquals(
            DarkMathEdit(text = "/4", cursor = 2),
            applyMathSelectionEdit(current = "12", selectionStart = 99, selectionEnd = -5, replacement = "÷4"),
        )
    }

    @Test
    fun selectionEditRejectsInvalidOrOverLongInputWithoutChangingDraft() {
        assertNull(applyMathSelectionEdit(current = "12", selectionStart = 1, selectionEnd = 1, replacement = "a"))
        assertNull(
            applyMathSelectionEdit(
                current = "12",
                selectionStart = 1,
                selectionEnd = 1,
                replacement = "3",
                maxLength = 2,
            ),
        )
        assertNull(
            applyMathSelectionEdit(
                current = "12",
                selectionStart = 1,
                selectionEnd = 1,
                replacement = "34",
                maxLength = 3,
            ),
        )
    }

    @Test
    fun selectionEditReplacingSelectionWithNothingKeepsCursorAtRangeStart() {
        assertEquals(
            DarkMathEdit(text = "13", cursor = 1),
            applyMathSelectionEdit(current = "123", selectionStart = 1, selectionEnd = 2, replacement = " "),
        )
    }

    @Test
    fun cursorIndexMapsRawPrefixThroughNormalization() {
        assertEquals(0, normalizedMathCursorIndex("12×3", -3))
        assertEquals(2, normalizedMathCursorIndex("12×3", 2))
        assertEquals(4, normalizedMathCursorIndex("12×3", 4))
        assertEquals(4, normalizedMathCursorIndex("12×3", 99))
        assertEquals(2, normalizedMathCursorIndex("12 + 3", 3))
        assertEquals(3, normalizedMathCursorIndex("12 + 3", 4))
        assertEquals(1, normalizedMathCursorIndex("1,2", 2))
    }

    @Test
    fun displayFoldingUsesCalculatorGlyphs() {
        assertEquals("128−20", darkDisplayExpression("128-20"))
        assertEquals("12×3", darkDisplayExpression("12*3"))
        assertEquals("10÷4", darkDisplayExpression("10/4"))
        assertEquals("(12+3)×2", darkDisplayExpression("(12+3)*2"))
    }

    @Test
    fun draftAcceptsParenthesesWithoutCrowdingTheGrammar() {
        fun press(vararg keys: DarkExpressionKey): DarkExpressionDraft = keys.fold(DarkExpressionDraft()) { draft, key -> draft.press(key) }

        assertEquals("(", press(DarkExpressionKey.LEFT_PAREN).expression)
        assertEquals(
            "(12+3)×2",
            press(
                DarkExpressionKey.LEFT_PAREN,
                DarkExpressionKey.ONE,
                DarkExpressionKey.TWO,
                DarkExpressionKey.PLUS,
                DarkExpressionKey.THREE,
                DarkExpressionKey.RIGHT_PAREN,
                DarkExpressionKey.MULTIPLY,
                DarkExpressionKey.TWO,
            ).expression,
        )
        assertEquals("12", press(DarkExpressionKey.ONE, DarkExpressionKey.TWO, DarkExpressionKey.LEFT_PAREN).expression)
        assertEquals(
            "12",
            press(DarkExpressionKey.ONE, DarkExpressionKey.TWO, DarkExpressionKey.RIGHT_PAREN).expression,
        )
        assertEquals(
            "1+(",
            press(DarkExpressionKey.ONE, DarkExpressionKey.PLUS, DarkExpressionKey.LEFT_PAREN).expression,
        )
        assertEquals(
            "(1)",
            press(
                DarkExpressionKey.LEFT_PAREN,
                DarkExpressionKey.ONE,
                DarkExpressionKey.RIGHT_PAREN,
            ).expression,
        )
        assertEquals(
            "1+(2",
            press(
                DarkExpressionKey.ONE,
                DarkExpressionKey.PLUS,
                DarkExpressionKey.LEFT_PAREN,
                DarkExpressionKey.TWO,
            ).expression,
        )
        assertEquals(
            "(",
            press(
                DarkExpressionKey.LEFT_PAREN,
                DarkExpressionKey.ONE,
                DarkExpressionKey.DELETE,
            ).expression,
        )
    }

    @Test
    fun draftReplaceFromInputNormalizesOrRejects() {
        assertEquals("12*3", DarkExpressionDraft("9").replaceFromInput("12×3")?.expression)
        assertEquals("", DarkExpressionDraft("9").replaceFromInput("  ")?.expression)
        assertNull(DarkExpressionDraft("9").replaceFromInput("12a3"))
    }

    @Test
    fun incompletePrefixesArePendingWhileMalformedOrTypedErrorsAreNot() {
        assertEquals(true, darkExpressionIsIncomplete("12+"))
        assertEquals(true, darkExpressionIsIncomplete("(3+4"))
        assertEquals(true, darkExpressionIsIncomplete("12."))
        assertEquals(true, darkExpressionIsIncomplete("12×"))
        assertEquals(false, darkExpressionIsIncomplete(""))
        assertEquals(false, darkExpressionIsIncomplete("12"))
        assertEquals(false, darkExpressionIsIncomplete("1-2"))
        assertEquals(false, darkExpressionIsIncomplete("1+2)"))
        assertEquals(false, darkExpressionIsIncomplete("((1))"))
    }
}
