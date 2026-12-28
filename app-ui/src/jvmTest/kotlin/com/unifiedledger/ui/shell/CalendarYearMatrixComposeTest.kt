package com.unifiedledger.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Density
import com.unifiedledger.application.YearPresence
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class CalendarYearMatrixComposeTest {
    @Test
    fun manualScrollUpdatesFocusedMonthLabelAndPreviousMonthTarget() {
        val yearState = mutableStateOf(2024)
        val scene = createMatrixScene(yearState = yearState, width = 380, height = 720, fontScale = 1f)
        try {
            settle(scene)
            assertEquals("2024年1月", scene.topmostMonthLabel(2024))
            repeat(2) {
                scene.swipe(from = Offset(190f, 540f), to = Offset(190f, 120f), steps = 10)
            }
            settle(scene)
            val scrolled = scene.topmostMonthLabel(2024)
            assertNotEquals("2024年1月", scrolled, "manual scrolling must update the active month label")
            val scrolledMonth =
                Regex("2024年(\\d+)月")
                    .matchEntire(scrolled)
                    ?.groupValues
                    ?.get(1)
                    ?.toInt()
            assertNotNull(scrolledMonth)
            assertTrue(scrolledMonth > 1, "scrolling down must move past January, got $scrolled")

            scene.clickDescription("上一月")
            settle(scene)
            assertEquals(
                "2024年${scrolledMonth - 1}月",
                scene.topmostMonthLabel(2024),
                "the previous-month target must follow the scrolled-to month",
            )
        } finally {
            scene.close()
        }
    }

    @Test
    fun changingTheYearResetsFocusedMonthAndScrollsBackToJanuary() {
        val yearState = mutableStateOf(2024)
        val scene = createMatrixScene(yearState = yearState, width = 380, height = 720, fontScale = 1f)
        try {
            settle(scene)
            repeat(2) {
                scene.swipe(from = Offset(190f, 540f), to = Offset(190f, 120f), steps = 10)
            }
            settle(scene)
            assertNotEquals("2024年1月", scene.topmostMonthLabel(2024))

            yearState.value = 2025
            settle(scene)
            assertEquals("2025年1月", scene.topmostMonthLabel(2025))
            val januaryNodes = scene.allNodes().count { node -> node.exactTexts().contains("2025年1月") }
            assertTrue(januaryNodes >= 2, "the January month card must be composed at the top after a year change")
        } finally {
            scene.close()
        }
    }

    @Test
    fun userDragInterruptingProgrammaticScrollKeepsActualVisibleMonth() {
        val yearState = mutableStateOf(2024)
        val scene = createMatrixScene(yearState = yearState, width = 380, height = 720, fontScale = 1f, reducedMotion = false)
        try {
            settle(scene)
            assertEquals("2024年1月", scene.topmostMonthLabel(2024))
            // Start an animated programmatic jump to February, then let a user drag interrupt it
            // before the animation can reach the target.
            scene.clickDescription("下一月")
            scene.swipe(from = Offset(190f, 540f), to = Offset(190f, 490f), steps = 2)
            settle(scene)
            assertEquals(
                "2024年1月",
                scene.topmostMonthLabel(2024),
                "an interrupted programmatic scroll must report the actual visible month, not the unreached target",
            )
        } finally {
            scene.close()
        }
    }

    @Test
    fun matrixHeaderStaysReachableOnANarrowLargeFontScreen() {
        val yearState = mutableStateOf(2024)
        var dismissed = 0
        val scene =
            ImageComposeScene(width = 280, height = 600, density = Density(1f, fontScale = 2f)) {
                DarkLedgerTheme(darkTheme = true) {
                    CalendarYearMatrixOverlay(
                        year = yearState.value,
                        state = CalendarYearReadState.Ready(YearPresence(2024, setOf(LocalDate(2024, 6, 1)))),
                        privacyHidden = false,
                        reducedMotion = true,
                        onSelectYear = { yearState.value = it },
                        onSelectDate = {},
                        onRetry = {},
                        onDismiss = { dismissed += 1 },
                    )
                }
            }
        try {
            settle(scene)
            val title = assertNotNull(scene.findText(CALENDAR_YEAR_MATRIX_TITLE), "matrix title must render at large font")
            val closeNode = scene.clickNode { node -> node.containsLabel(CALENDAR_YEAR_MATRIX_CLOSE) }
            val closeBounds = closeNode.boundsInRoot
            assertTrue(closeBounds.left >= 0f && closeBounds.right <= 280f, "close control must stay inside the narrow viewport")
            assertTrue(closeBounds.top >= 0f && closeBounds.bottom <= 600f, "close control must stay inside the vertical viewport")
            assertTrue(
                title.boundsInRoot.right <= closeBounds.left,
                "the title (${title.boundsInRoot}) and close control ($closeBounds) must not overlap",
            )
            assertEquals(1, dismissed, "the matrix close control must remain clickable at large font scale")
        } finally {
            scene.close()
        }
    }

    private fun createMatrixScene(
        yearState: MutableState<Int>,
        width: Int,
        height: Int,
        fontScale: Float,
        reducedMotion: Boolean = true,
    ): ImageComposeScene =
        ImageComposeScene(
            width = width,
            height = height,
            density = Density(1f, fontScale = fontScale),
            coroutineContext = Dispatchers.Unconfined,
        ) {
            MatrixHost(yearState, reducedMotion)
        }

    @Composable
    private fun MatrixHost(
        yearState: MutableState<Int>,
        reducedMotion: Boolean,
    ) {
        val year = yearState.value
        DarkLedgerTheme(darkTheme = true) {
            CalendarYearMatrixOverlay(
                year = year,
                state = CalendarYearReadState.Ready(YearPresence(year, setOf(LocalDate(year, 6, 1)))),
                privacyHidden = false,
                reducedMotion = reducedMotion,
                onSelectYear = { yearState.value = it },
                onSelectDate = {},
                onRetry = {},
                onDismiss = {},
            )
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
private fun ImageComposeScene.topmostMonthLabel(year: Int): String {
    val pattern = Regex("${year}年\\d+月")
    val candidates =
        allNodes()
            .filter { node -> node.boundsInRoot.width < 300f && node.boundsInRoot.height < 120f }
            .flatMap { node -> node.exactTexts().map { text -> node to text } }
            .filter { (_, text) -> pattern.matches(text) }
            .sortedBy { (node, _) -> node.boundsInRoot.top }
    val top = candidates.firstOrNull()
    assertNotNull(top, "month stepper label for $year not found")
    return top.second
}
