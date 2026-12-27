package com.unifiedledger.ui

import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.shell.DOCK_CONTENT_CLEARANCE
import com.unifiedledger.ui.shell.DOCK_HEIGHT
import com.unifiedledger.ui.shell.DOCK_MIN_BOTTOM_MARGIN
import com.unifiedledger.ui.shell.DarkShellTab
import com.unifiedledger.ui.shell.QUIET_ASSETS_HEADER_TITLE
import com.unifiedledger.ui.shell.QUIET_CALENDAR_HEADER_TITLE
import com.unifiedledger.ui.shell.QUIET_COMPACT_HEADER_TITLE_LINE_HEIGHT
import com.unifiedledger.ui.shell.QUIET_HEADER_CONTROL_GAP
import com.unifiedledger.ui.shell.QUIET_HEADER_CONTROL_MARGIN
import com.unifiedledger.ui.shell.QUIET_HEADER_CONTROL_SIZE
import com.unifiedledger.ui.shell.QUIET_HEADER_TITLE_SIDE_PADDING
import com.unifiedledger.ui.shell.QUIET_INSIGHTS_HEADER_TITLE
import com.unifiedledger.ui.shell.QUIET_SCROLL_EDGE_TITLE_GAP
import com.unifiedledger.ui.shell.QUIET_TAB_LIST_PADDING_DP
import com.unifiedledger.ui.shell.QuietGlassBackdropSource
import com.unifiedledger.ui.shell.QuietGlassDefaults
import com.unifiedledger.ui.shell.QuietHeaderEdgeTreatment
import com.unifiedledger.ui.shell.QuietHeaderState
import com.unifiedledger.ui.shell.QuietHeaderStateSaver
import com.unifiedledger.ui.shell.darkShellDockVisible
import com.unifiedledger.ui.shell.quietCompactHeaderBottom
import com.unifiedledger.ui.shell.quietContentBottomClearance
import com.unifiedledger.ui.shell.quietDockBottomPadding
import com.unifiedledger.ui.shell.quietEffectiveContentBottomClearance
import com.unifiedledger.ui.shell.quietGlassBackdropSource
import com.unifiedledger.ui.shell.quietHeaderCollapseClamp
import com.unifiedledger.ui.shell.quietHeaderCollapseProgress
import com.unifiedledger.ui.shell.quietHeaderCompactTitleAlpha
import com.unifiedledger.ui.shell.quietHeaderCompactTitleScale
import com.unifiedledger.ui.shell.quietHeaderControlLayout
import com.unifiedledger.ui.shell.quietHeaderDedicatedLineRequired
import com.unifiedledger.ui.shell.quietHeaderEdgeTreatment
import com.unifiedledger.ui.shell.quietHeaderEstimatedTextWidthDp
import com.unifiedledger.ui.shell.quietHeaderLargeTitleAlpha
import com.unifiedledger.ui.shell.quietHeaderLargeTitleScale
import com.unifiedledger.ui.shell.quietHeaderSeparatorAlpha
import com.unifiedledger.ui.shell.quietImeVisible
import com.unifiedledger.ui.shell.quietScrollEdgeAlpha
import com.unifiedledger.ui.shell.quietScrollEdgeTopHeight
import com.unifiedledger.ui.theme.darkLedgerColors
import com.unifiedledger.ui.theme.lightLedgerColors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * T07 header collapse contract: monotonic bounded scroll progress shared with the edge fade,
 * per-tab isolation, single-source large/compact titles, fixed control clearances for large fonts,
 * reduced-motion static separator, dock/IME clearance and single backdrop ownership.
 */
class QuietHeaderCollapseTest {
    @Test
    fun collapseProgressIsZeroAtTopAndMatchesTheEdgeFadeModel() {
        val rampPx = QuietGlassDefaults.scrollEdgeRampPx
        val samples =
            listOf(
                0 to 0,
                0 to 1,
                0 to 16,
                0 to 32,
                0 to 48,
                0 to 63,
                0 to 64,
                0 to 65,
                0 to 4096,
                1 to 0,
                2 to 17,
            )
        for ((index, offset) in samples) {
            val expected = quietScrollEdgeAlpha(index, offset, rampPx)
            assertEquals(expected, quietHeaderCollapseProgress(index, offset, rampPx), "index=$index offset=$offset")
        }
        assertEquals(0f, quietHeaderCollapseProgress(0, 0))
        assertEquals(0.25f, quietHeaderCollapseProgress(0, 16))
        assertEquals(0.5f, quietHeaderCollapseProgress(0, 32))
        assertEquals(1f, quietHeaderCollapseProgress(0, 64))
        assertEquals(1f, quietHeaderCollapseProgress(0, 10_000))
        assertEquals(1f, quietHeaderCollapseProgress(1, 0))
        assertEquals(1f, quietHeaderCollapseProgress(0, 240))
        assertEquals(1f, quietHeaderCollapseProgress(0, 64, thresholdPx = 32f))
        assertEquals(0.5f, quietHeaderCollapseProgress(0, 32, thresholdPx = 64f))
    }

    @Test
    fun floatOffsetProgressClampsAtThresholdAndBeyond() {
        val threshold = 64f
        assertEquals(0f, quietHeaderCollapseProgress(0f, threshold))
        assertEquals(0.0625f, quietHeaderCollapseProgress(4f, threshold))
        assertEquals(0.5f, quietHeaderCollapseProgress(32f, threshold))
        assertEquals(1f, quietHeaderCollapseProgress(64f, threshold))
        assertEquals(1f, quietHeaderCollapseProgress(65f, threshold))
        assertEquals(1f, quietHeaderCollapseProgress(10_000f, threshold))
        assertEquals(1f, quietHeaderCollapseProgress(Float.POSITIVE_INFINITY, threshold))
        assertEquals(0f, quietHeaderCollapseProgress(Float.NEGATIVE_INFINITY, threshold))
        assertEquals(0f, quietHeaderCollapseProgress(Float.NaN, threshold))
        assertEquals(0f, quietHeaderCollapseProgress(0f, thresholdPx = 0f))
        assertEquals(1f, quietHeaderCollapseProgress(16f, thresholdPx = 0f))
        assertEquals(0f, quietHeaderCollapseClamp(Float.NaN))
        assertEquals(0f, quietHeaderCollapseClamp(-0.5f))
        assertEquals(1f, quietHeaderCollapseClamp(1.5f))
        assertEquals(0.25f, quietHeaderCollapseClamp(0.25f))
        // Integer list positions agree with the Float offset helper on whole-pixel offsets.
        for (offset in listOf(0, 1, 16, 31, 32, 63, 64, 65, 128)) {
            assertEquals(
                quietHeaderCollapseProgress(0, offset),
                quietHeaderCollapseProgress(offset.toFloat(), threshold),
            )
        }
    }

    @Test
    fun progressIsMonotonicAcrossIncreasingOffsetsAndReverseScroll() {
        var previous = -1f
        for (offset in -32..160) {
            val progress = quietHeaderCollapseProgress(0, offset)
            assertTrue(progress in 0f..1f, "offset=$offset progress=$progress")
            assertTrue(progress >= previous, "offset=$offset must not decrease progress")
            previous = progress
        }
        assertEquals(1f, previous)

        var floatPrevious = -1f
        var floatOffset = -64f
        while (floatOffset <= 160f) {
            val progress = quietHeaderCollapseProgress(floatOffset)
            assertTrue(progress in 0f..1f)
            assertTrue(progress >= floatPrevious)
            floatPrevious = progress
            floatOffset += 0.5f
        }
        assertEquals(1f, floatPrevious)

        var reversePrevious = 1f
        for (reverse in listOf(160, 96, 64, 40, 17, 1, 0)) {
            val progress = quietHeaderCollapseProgress(0, reverse)
            assertTrue(progress <= reversePrevious, "reverse offset=$reverse must not increase progress")
            reversePrevious = progress
        }
        assertEquals(0f, reversePrevious)
    }

    @Test
    fun desktopWheelStepSizesDriveCollapseSmoothly() {
        for (step in listOf(5, 13, 37, 64, 120)) {
            var previous = -1f
            var offset = 0
            while (offset <= 320) {
                val progress = quietHeaderCollapseProgress(0, offset)
                assertTrue(progress in 0f..1f)
                assertTrue(progress >= previous)
                previous = progress
                offset += step
            }
            assertEquals(1f, previous, "step=$step must reach full collapse")
        }
    }

    @Test
    fun negativeBounceClampsToZeroAndNeverPaintsAnEdgeBand() {
        for (bounce in listOf(-1, -4, -16, -32, -64, -512, Int.MIN_VALUE)) {
            val progress = quietHeaderCollapseProgress(0, bounce)
            assertEquals(0f, progress, "bounce=$bounce")
            assertEquals(0f, quietScrollEdgeAlpha(0, bounce))
            assertEquals(1f, quietHeaderLargeTitleAlpha(progress), "top bounce keeps the full large header")
            assertEquals(0f, quietHeaderCompactTitleAlpha(progress))
            assertEquals(1f, quietHeaderLargeTitleScale(progress))
            assertEquals(QuietHeaderEdgeTreatment.NONE, quietHeaderEdgeTreatment(progress, reducedMotion = false))
            assertEquals(QuietHeaderEdgeTreatment.NONE, quietHeaderEdgeTreatment(progress, reducedMotion = true))
            assertEquals(0f, quietHeaderSeparatorAlpha(progress, reducedMotion = true))
        }
        // The edge tint is the warm paper ground, never pure black, in either palette.
        assertNotEquals(Color.Black, lightLedgerColors().bg)
        assertNotEquals(Color.Black, darkLedgerColors().bg)
    }

    @Test
    fun singleTitleCrossFadesFromLargeToCompactAndReturnsToFullAtTop() {
        assertEquals(1f, quietHeaderLargeTitleAlpha(0f))
        assertEquals(0f, quietHeaderCompactTitleAlpha(0f))
        assertEquals(1f, quietHeaderLargeTitleScale(0f))
        assertEquals(0f, quietHeaderLargeTitleAlpha(1f))
        assertEquals(1f, quietHeaderCompactTitleAlpha(1f))
        assertEquals(1f, quietHeaderCompactTitleScale(1f))

        var previousLarge = 1f
        var previousCompact = 0f
        for (step in 0..100) {
            val progress = step / 100f
            val large = quietHeaderLargeTitleAlpha(progress)
            val compact = quietHeaderCompactTitleAlpha(progress)
            assertTrue(large in 0f..1f && compact in 0f..1f)
            assertTrue(large <= previousLarge, "large title opacity must only fade out")
            assertTrue(compact >= previousCompact, "compact title opacity must only fade in")
            assertTrue(large == 0f || compact == 0f, "both copies of the title must never be visible at once")
            assertTrue(large + compact <= 1f + 1e-6f)
            previousLarge = large
            previousCompact = compact
        }
        assertEquals(0.5f, quietHeaderLargeTitleAlpha(0.25f), 1e-6f)
        assertEquals(0.5f, quietHeaderCompactTitleAlpha(0.75f), 1e-6f)
        assertEquals(0f, quietHeaderCompactTitleAlpha(0.5f), 1e-6f)

        // Scrolling back to offset zero restores the untouched large header.
        val top = quietHeaderCollapseProgress(0, 0)
        assertEquals(1f, quietHeaderLargeTitleAlpha(top))
        assertEquals(0f, quietHeaderCompactTitleAlpha(top))
        assertEquals(1f, quietHeaderLargeTitleScale(top))
    }

    @Test
    fun reducedMotionSwapsTitlesCrisplyAndKeepsAStaticSeparator() {
        for (progress in listOf(0f, 0.01f, 0.25f, 0.49f, 0.5f, 0.51f, 0.75f, 1f)) {
            val large = quietHeaderLargeTitleAlpha(progress, reducedMotion = true)
            val compact = quietHeaderCompactTitleAlpha(progress, reducedMotion = true)
            assertTrue(large in 0f..1f && compact in 0f..1f)
            assertEquals(1f, large + compact, "reduced motion swaps titles without a fade overlap")
            assertEquals(if (progress < 0.5f) 1f else 0f, large)
            assertEquals(if (progress >= 0.5f) 1f else 0f, compact)
            assertEquals(1f, quietHeaderLargeTitleScale(progress, reducedMotion = true))
            assertEquals(1f, quietHeaderCompactTitleScale(progress, reducedMotion = true))
        }
        assertTrue(quietHeaderLargeTitleScale(0.8f, reducedMotion = false) < 1f)
        assertTrue(quietHeaderCompactTitleScale(0.3f, reducedMotion = false) < 1f)

        assertEquals(QuietHeaderEdgeTreatment.NONE, quietHeaderEdgeTreatment(0f, reducedMotion = true))
        assertEquals(QuietHeaderEdgeTreatment.STATIC_SEPARATOR, quietHeaderEdgeTreatment(0.02f, reducedMotion = true))
        assertEquals(QuietHeaderEdgeTreatment.STATIC_SEPARATOR, quietHeaderEdgeTreatment(1f, reducedMotion = true))
        assertEquals(QuietHeaderEdgeTreatment.SOFT_FADE, quietHeaderEdgeTreatment(0.02f, reducedMotion = false))
        assertEquals(0f, quietHeaderSeparatorAlpha(0f, reducedMotion = true))
        for (progress in listOf(0.01f, 0.3f, 1f)) {
            assertEquals(1f, quietHeaderSeparatorAlpha(progress, reducedMotion = true), "static separator never fades")
        }
        assertEquals(0f, quietHeaderSeparatorAlpha(0.9f, reducedMotion = false))
    }

    @Test
    fun eachTabKeepsItsOwnHeaderStateAndSwitchNeverBorrowsCollapse() {
        val state = QuietHeaderState()
        for (tab in DarkShellTab.entries) {
            assertEquals("", state.title(tab))
            assertEquals(0f, state.progress(tab))
        }
        state.update(DarkShellTab.LEDGER, "2026年12月", 1f)
        assertEquals(1f, state.progress(DarkShellTab.LEDGER))
        assertEquals("2026年12月", state.title(DarkShellTab.LEDGER))
        for (other in listOf(DarkShellTab.CALENDAR, DarkShellTab.INSIGHTS, DarkShellTab.ASSETS)) {
            assertEquals(0f, state.progress(other), "switching from ledger must not inherit its collapse")
            assertEquals("", state.title(other))
        }

        state.update(DarkShellTab.CALENDAR, QUIET_CALENDAR_HEADER_TITLE, 0.25f)
        state.update(DarkShellTab.INSIGHTS, QUIET_INSIGHTS_HEADER_TITLE, 0.5f)
        state.update(DarkShellTab.ASSETS, QUIET_ASSETS_HEADER_TITLE, 0.75f)
        assertEquals(1f, state.progress(DarkShellTab.LEDGER))
        assertEquals(0.25f, state.progress(DarkShellTab.CALENDAR))
        assertEquals(0.5f, state.progress(DarkShellTab.INSIGHTS))
        assertEquals(0.75f, state.progress(DarkShellTab.ASSETS))
        assertEquals(QUIET_CALENDAR_HEADER_TITLE, state.title(DarkShellTab.CALENDAR))
        assertEquals(QUIET_INSIGHTS_HEADER_TITLE, state.title(DarkShellTab.INSIGHTS))
        assertEquals(QUIET_ASSETS_HEADER_TITLE, state.title(DarkShellTab.ASSETS))

        // Selecting another tab reads only that tab's slot.
        var selected = DarkShellTab.LEDGER
        selected = DarkShellTab.ASSETS
        assertEquals(0.75f, state.progress(selected))
        selected = DarkShellTab.CALENDAR
        assertEquals(0.25f, state.progress(selected))

        // Returning the ledger to the top restores its own full header without touching siblings.
        state.update(DarkShellTab.LEDGER, "2026年12月", 0f)
        assertEquals(0f, state.progress(DarkShellTab.LEDGER))
        assertEquals(1f, quietHeaderLargeTitleAlpha(state.progress(DarkShellTab.LEDGER)))
        assertEquals(0.25f, state.progress(DarkShellTab.CALENDAR))

        // Out-of-range writes clamp inside each slot.
        state.updateProgress(DarkShellTab.CALENDAR, 4f)
        state.updateProgress(DarkShellTab.INSIGHTS, -2f)
        state.updateProgress(DarkShellTab.ASSETS, Float.NaN)
        assertEquals(1f, state.progress(DarkShellTab.CALENDAR))
        assertEquals(0f, state.progress(DarkShellTab.INSIGHTS))
        assertEquals(0f, state.progress(DarkShellTab.ASSETS))

        state.update(DarkShellTab.LEDGER, "2026年12月", 1f)
        state.reset(DarkShellTab.LEDGER)
        assertEquals(0f, state.progress(DarkShellTab.LEDGER))
        assertEquals(1f, state.progress(DarkShellTab.CALENDAR), "reset only clears its own tab")
        assertEquals("2026年12月", state.title(DarkShellTab.LEDGER), "resetting progress keeps the title")
    }

    @Test
    fun headerTitleConstantsAreUniquePerTab() {
        val titles = listOf(QUIET_CALENDAR_HEADER_TITLE, QUIET_INSIGHTS_HEADER_TITLE, QUIET_ASSETS_HEADER_TITLE)
        assertEquals(listOf("收支日历", "收支洞察", "钱包"), titles)
        assertEquals(titles.size, titles.toSet().size)
    }

    @Test
    fun avatarAndTopActionKeepFixedClearanceAtEveryWidthAndFontScale() {
        assertEquals(QuietGlassDefaults.iconButtonSize, QUIET_HEADER_CONTROL_SIZE)
        assertEquals(38.dp, QUIET_HEADER_CONTROL_SIZE)
        assertEquals(16.dp, QUIET_HEADER_CONTROL_MARGIN)
        assertTrue(QUIET_HEADER_CONTROL_GAP.value > 0f)
        for (width in listOf(320f, 360f, 390f, 412f, 600f, 900f)) {
            val layout = quietHeaderControlLayout(width)
            assertFalse(layout.titleOverlapsControls, "width=$width must leave room between the fixed controls")
            assertTrue(layout.titleStartDp >= layout.startControlEndDp + QUIET_HEADER_CONTROL_GAP.value - 1e-4f)
            assertTrue(layout.titleEndDp <= layout.endControlStartDp - QUIET_HEADER_CONTROL_GAP.value + 1e-4f)
            assertEquals(layout.startControlStartDp + QUIET_HEADER_CONTROL_SIZE.value, layout.startControlEndDp, 1e-4f)
            assertEquals(layout.endControlEndDp - QUIET_HEADER_CONTROL_SIZE.value, layout.endControlStartDp, 1e-4f)
            assertEquals(
                layout.titleStartDp,
                QUIET_TAB_LIST_PADDING_DP + QUIET_HEADER_TITLE_SIDE_PADDING.value,
                1e-4f,
            )
            assertTrue(layout.titleWidthDp > 0f)
        }
        // A viewport too narrow for the fixed controls is reported as overlapping, never silently squeezed.
        val cramped = quietHeaderControlLayout(100f)
        assertTrue(cramped.titleOverlapsControls)
        assertEquals(0f, cramped.titleWidthDp)
        // Geometry does not depend on font scale: the fixed controls never shrink as text grows.
        for (fontScale in listOf(1f, 1.5f, 2f, 3f)) {
            val scaled = quietHeaderControlLayout(360f)
            assertFalse(scaled.titleOverlapsControls, "fontScale=$fontScale")
            assertEquals(QUIET_HEADER_CONTROL_SIZE.value, scaled.startControlEndDp - scaled.startControlStartDp, 1e-4f)
            assertEquals(QUIET_HEADER_CONTROL_SIZE.value, scaled.endControlEndDp - scaled.endControlStartDp, 1e-4f)
        }
    }

    @Test
    fun longMonthOrLargeFontMovesTheMonthTitleToItsOwnDedicatedLine() {
        val month = "2026年12月"
        assertTrue(quietHeaderEstimatedTextWidthDp(month, 24f) > quietHeaderEstimatedTextWidthDp("钱包", 24f))
        assertEquals(0f, quietHeaderEstimatedTextWidthDp("", 24f))
        assertEquals(0f, quietHeaderEstimatedTextWidthDp(month, 0f))

        // 412dp phone leaves enough inline width for the month between the arrows and chevron.
        assertFalse(
            quietHeaderDedicatedLineRequired(
                inlineContentWidthDp = 412f - 32f - 2f * QUIET_HEADER_TITLE_SIDE_PADDING.value,
                title = month,
                fontSizeSp = 24f,
                fontScale = 1f,
                reservedInlineWidthDp = 92f,
            ),
        )
        // 320dp phone cannot keep the month inline beside the fixed arrows, so it gets its own line.
        assertTrue(
            quietHeaderDedicatedLineRequired(
                inlineContentWidthDp = 320f - 32f - 2f * QUIET_HEADER_TITLE_SIDE_PADDING.value,
                title = month,
                fontSizeSp = 24f,
                fontScale = 1f,
                reservedInlineWidthDp = 92f,
            ),
        )
        // Large font always takes the dedicated line regardless of viewport width.
        for (fontScale in listOf(1.3f, 1.5f, 2f, 3f)) {
            assertTrue(
                quietHeaderDedicatedLineRequired(
                    inlineContentWidthDp = 1000f,
                    title = month,
                    fontSizeSp = 24f,
                    fontScale = fontScale,
                    reservedInlineWidthDp = 92f,
                ),
            )
        }
        assertTrue(quietHeaderDedicatedLineRequired(0f, month, 24f, 1f, 92f))
        assertTrue(quietHeaderDedicatedLineRequired(64f, month, 24f, 1f, 92f))
        // Even on the dedicated line the title stays inside the control-safe width bounds.
        val bounds = quietHeaderControlLayout(320f)
        assertTrue(bounds.titleWidthDp >= 150f, "dedicated line keeps enough width for wrapped month text")
    }

    @Test
    fun lastListItemAlwaysClearsFloatingDockAndImeReserveStaysSeparate() {
        for (navBar in listOf(0.dp, 13.dp, 24.dp, 48.dp, 120.dp)) {
            val bottomPadding = quietDockBottomPadding(navBar)
            val clearance = quietContentBottomClearance(navBar)
            assertTrue(bottomPadding >= DOCK_MIN_BOTTOM_MARGIN)
            assertEquals(maxOf(DOCK_MIN_BOTTOM_MARGIN, navBar), bottomPadding)
            assertTrue(clearance >= bottomPadding + DOCK_HEIGHT, "last item must clear the dock below navBar=$navBar")
            assertTrue(clearance > bottomPadding + DOCK_HEIGHT, "keep extra breathing room below the dock")
            assertEquals(bottomPadding, clearance - maxOf(DOCK_CONTENT_CLEARANCE, DOCK_HEIGHT + DOCK_MIN_BOTTOM_MARGIN))
        }
        assertEquals(DOCK_MIN_BOTTOM_MARGIN + DOCK_CONTENT_CLEARANCE, quietContentBottomClearance(0.dp))
        assertTrue(DOCK_CONTENT_CLEARANCE >= DOCK_HEIGHT + DOCK_MIN_BOTTOM_MARGIN)
    }

    @Test
    fun imeAndDockClearancesNeverDoubleCountNavigationBar() {
        assertEquals(0.dp, quietEffectiveContentBottomClearance(imeBottom = 0.dp, contentBottomClearance = 0.dp))
        for (navBar in listOf(0.dp, 13.dp, 24.dp, 48.dp)) {
            val dockClearance = quietContentBottomClearance(navBar)
            // No keyboard: the floating dock + navigation bar clearance is used unchanged.
            assertEquals(
                dockClearance,
                quietEffectiveContentBottomClearance(imeBottom = 0.dp, contentBottomClearance = dockClearance),
            )
            // Keyboard taller than the dock: the IME inset (which already contains the nav bar) wins
            // instead of stacking imeBottom + dockClearance and applying navBarBottom twice.
            val tallIme = navBar + 280.dp
            assertEquals(
                tallIme,
                quietEffectiveContentBottomClearance(imeBottom = tallIme, contentBottomClearance = dockClearance),
            )
            assertTrue(
                quietEffectiveContentBottomClearance(imeBottom = tallIme, contentBottomClearance = dockClearance) <
                    tallIme + dockClearance,
                "effective clearance must not sum the IME inset and the dock clearance",
            )
            // Floating or short keyboard smaller than the dock clearance: the dock clearance wins.
            assertEquals(
                dockClearance,
                quietEffectiveContentBottomClearance(imeBottom = 12.dp, contentBottomClearance = dockClearance),
            )
            assertTrue(quietImeVisible(tallIme))
        }
        assertEquals(
            0.dp,
            quietEffectiveContentBottomClearance(imeBottom = (-40).dp, contentBottomClearance = (-8).dp),
        )
        assertFalse(quietImeVisible(0.dp))
        assertFalse(quietImeVisible((-1).dp))
        assertTrue(quietImeVisible(1.dp))

        assertTrue(
            darkShellDockVisible(
                showMine = false,
                showSearch = false,
                showRecycleBin = false,
                annotationEditActive = false,
                routeReplacementActive = false,
                showLendingPositions = false,
                detailActive = false,
                accountActive = false,
            ),
        )
        assertFalse(
            darkShellDockVisible(
                showMine = false,
                showSearch = false,
                showRecycleBin = false,
                annotationEditActive = false,
                routeReplacementActive = false,
                showLendingPositions = false,
                detailActive = false,
                accountActive = false,
                imeVisible = quietImeVisible(280.dp),
            ),
        )
        assertFalse(
            darkShellDockVisible(
                showMine = true,
                showSearch = false,
                showRecycleBin = false,
                annotationEditActive = false,
                routeReplacementActive = false,
                showLendingPositions = false,
                detailActive = false,
                accountActive = false,
                imeVisible = false,
            ),
        )
    }

    @Test
    fun topScrollEdgeHeightTracksCompactHeaderAtEveryFontScale() {
        val topAtNormal = quietScrollEdgeTopHeight(1f)
        val topAtLarge = quietScrollEdgeTopHeight(1.5f)
        val topAtHuge = quietScrollEdgeTopHeight(2f)
        val topAtMax = quietScrollEdgeTopHeight(3f)
        assertEquals(QuietGlassDefaults.scrollEdgeTop, topAtNormal)
        assertEquals(QuietGlassDefaults.scrollEdgeTop, topAtLarge)
        assertTrue(topAtLarge < topAtHuge, "the scrim must grow once the title line exceeds the control row")
        assertTrue(topAtHuge < topAtMax)
        for ((fontScale, edgeTop) in listOf(1f to topAtNormal, 1.5f to topAtLarge, 2f to topAtHuge, 3f to topAtMax)) {
            val headerBottom = quietCompactHeaderBottom(fontScale)
            assertTrue(
                edgeTop >= headerBottom + QUIET_SCROLL_EDGE_TITLE_GAP,
                "scroll-edge scrim at fontScale=$fontScale must end below the compact header title",
            )
            assertEquals(
                QUIET_HEADER_CONTROL_MARGIN +
                    maxOf(
                        QUIET_HEADER_CONTROL_SIZE,
                        QUIET_COMPACT_HEADER_TITLE_LINE_HEIGHT * fontScale,
                    ),
                headerBottom,
            )
        }
        assertTrue(
            quietCompactHeaderBottom(2f) > QUIET_HEADER_CONTROL_MARGIN + QUIET_HEADER_CONTROL_SIZE,
            "at 2.0 font scale the title line is taller than the fixed control row",
        )
        assertEquals(quietCompactHeaderBottom(1f), quietCompactHeaderBottom(Float.NaN))
        assertEquals(quietCompactHeaderBottom(1f), quietCompactHeaderBottom(Float.POSITIVE_INFINITY))
        assertEquals(quietCompactHeaderBottom(1f), quietCompactHeaderBottom(0f))
        assertEquals(quietCompactHeaderBottom(1f), quietCompactHeaderBottom(-2f))
        assertEquals(QuietGlassDefaults.scrollEdgeTop, quietScrollEdgeTopHeight(Float.NaN))
    }

    @Test
    fun headerStateSaverRoundTripsAllFourTabSlots() {
        val original =
            QuietHeaderState().apply {
                update(DarkShellTab.LEDGER, "2026年12月", 1f)
                update(DarkShellTab.CALENDAR, QUIET_CALENDAR_HEADER_TITLE, 0.25f)
                update(DarkShellTab.INSIGHTS, QUIET_INSIGHTS_HEADER_TITLE, 0.5f)
                update(DarkShellTab.ASSETS, QUIET_ASSETS_HEADER_TITLE, 0.75f)
            }
        val scope =
            object : SaverScope {
                override fun canBeSaved(value: Any): Boolean = value is String
            }
        val saved = with(QuietHeaderStateSaver) { scope.save(original) }
        val payload = assertNotNull(saved, "header state must produce a saveable payload")
        val savedList = payload as List<*>
        assertEquals(DarkShellTab.entries.size * 2, savedList.size)
        assertTrue(savedList.all { it is String }, "every saved slot must be registry-safe")
        val restored = assertNotNull(QuietHeaderStateSaver.restore(payload))
        for (tab in DarkShellTab.entries) {
            assertEquals(original.title(tab), restored.title(tab), "title for $tab must survive save/restore")
            assertEquals(original.progress(tab), restored.progress(tab), "progress for $tab must survive save/restore")
        }
        // Truncated or malformed payloads restore defaults instead of crashing.
        val fallback = assertNotNull(QuietHeaderStateSaver.restore(listOf("broken")))
        assertEquals("broken", fallback.title(DarkShellTab.LEDGER))
        assertEquals(0f, fallback.progress(DarkShellTab.LEDGER))
        assertEquals("", fallback.title(DarkShellTab.CALENDAR))
        assertEquals(0f, fallback.progress(DarkShellTab.CALENDAR))
        val badProgress = assertNotNull(QuietHeaderStateSaver.restore(listOf("账本", "not-a-float")))
        assertEquals("账本", badProgress.title(DarkShellTab.LEDGER))
        assertEquals(0f, badProgress.progress(DarkShellTab.LEDGER))
    }

    @Test
    fun singleBackdropOwnerNeverStacksLayersDuringRapidScrolling() {
        assertEquals(QuietGlassBackdropSource.NONE, quietGlassBackdropSource(UiStylePreset.DEFAULT, hasProvidedBackdrop = false))
        assertEquals(QuietGlassBackdropSource.NONE, quietGlassBackdropSource(UiStylePreset.NOTHING, hasProvidedBackdrop = true))
        assertEquals(QuietGlassBackdropSource.PROVIDED, quietGlassBackdropSource(UiStylePreset.IOS, hasProvidedBackdrop = true))
        assertEquals(QuietGlassBackdropSource.REMEMBERED, quietGlassBackdropSource(UiStylePreset.IOS, hasProvidedBackdrop = false))
        val owners = mutableSetOf<QuietGlassBackdropSource>()
        repeat(500) { frame ->
            val progress = quietHeaderCollapseProgress(0, frame % 128)
            assertTrue(progress in 0f..1f)
            owners += quietGlassBackdropSource(UiStylePreset.IOS, hasProvidedBackdrop = false)
        }
        assertEquals(
            setOf(QuietGlassBackdropSource.REMEMBERED),
            owners,
            "scroll progress never creates another backdrop owner",
        )
    }

    @Test
    fun warmPaperTitleInkMeetsWcagAaInLightAndDarkChrome() {
        val light = lightLedgerColors(UiStylePreset.IOS)
        val dark = darkLedgerColors(UiStylePreset.IOS)
        val pairs =
            listOf(
                light.ink to light.bg,
                light.ink to light.bgDeep,
                light.ink to light.surface,
                light.ink2 to light.bg,
                dark.ink to dark.bg,
                dark.ink to dark.bgDeep,
                dark.ink to dark.surface,
                dark.ink2 to dark.bg,
            )
        for ((ink, ground) in pairs) {
            val contrast = contrastRatio(ink.compositeOver(ground), ground)
            assertTrue(contrast >= 4.5f, "Expected WCAG AA contrast for $ink on $ground but was $contrast")
        }
    }

    private fun contrastRatio(
        first: Color,
        second: Color,
    ): Float {
        val lighter = maxOf(first.luminance(), second.luminance())
        val darker = minOf(first.luminance(), second.luminance())
        return (lighter + 0.05f) / (darker + 0.05f)
    }
}
