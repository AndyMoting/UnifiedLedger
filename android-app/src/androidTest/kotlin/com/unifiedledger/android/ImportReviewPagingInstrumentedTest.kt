package com.unifiedledger.android

import android.graphics.Rect
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** One logcat tag per case, so a shard's evidence can grep this case's readings out of the stream. */
private const val TAG = "ULImportReviewPaging"

/** The dark 「我的」 screen's pending-list next-page affordance and its loading text. */
private const val LOAD_MORE_TEXT = "加载更多"
private const val LOADING_MORE_TEXT = "正在加载更多…"

/** The Mine hub row that opens the import and pending-confirmation sub-page. */
private const val IMPORT_HUB_ROW_TEXT = "账单导入"

/** The import sub-page's intake action; proves the hub row was taken and the sub-page rendered. */
private const val IMPORT_SUBPAGE_MARKER = "选择账单文件导入"

/**
 * The import card subtitle prefix, the top-of-scroll marker. The hub's fixed top bar repeats
 * 账单导入 at every scroll position, so the card title can no longer prove the viewport is at the top.
 */
private const val IMPORT_SUBPAGE_TOP_MARKER = "选择账单格式后挑选文件"

/** A pending candidate row's signed amount text (`formatDarkPreviewSignedAmount` over `importCandidateAmountText`). */
private val AMOUNT_TEXT_REGEX = Regex("^[+-]?[0-9]+\\.[0-9]{2} CNY$")

/**
 * The bound on one page read's visible effect. The footer click issues one asynchronous keyset
 * read through the production gateway, so the next page is awaited instead of being asserted in
 * the same frame.
 */
private const val COMPLETION_WAIT_MILLIS = 60_000L

/** Bounded scroll budgets for the top/bottom trips and the stationary walk. */
private const val SCROLL_REVEAL_ATTEMPTS = 240
private const val WALK_SCAN_LIMIT = 800

/** Steps in each forward or backward leg of the initial pending-header sweep. */
private const val INITIAL_SWEEP_STEPS = 8

/**
 * The 加载更多 page-crossing contract of the dark shell's pending-candidate list, measured on the
 * rendered list at a three-page size (150 candidates at the product page size of 50).
 *
 * The candidate library is seeded through the real intake and published before the app opens.
 * This case launches the app, opens 「我的」 from the top-right avatar, enters the hub's 「账单导入」
 * sub-page, and crosses the three pages by explicitly scrolling to the footer and clicking 「加载更多」:
 *  - page one is awaited at 待确认明细（50）;
 *  - each click appends exactly one whole page (50 -> 100 -> 150), observed at the header after
 *    returning to the top because a lazy list disposes the off-screen header;
 *  - after page three the full page keeps the cursor non-null, so one more footer click issues the
 *    terminal empty read; the affordance disappears and the count stays 150;
 *  - the viewport then returns to the top once and walks the now-static list, proving the rows
 *    page by page, in review order, with no duplicate and no gap.
 *
 * Registered in `tools/ci/android-instrumented-inventory.txt` and
 * `tools/ci/android-instrumented-shards.txt`; the ordinary device shard executes it.
 */
@RunWith(AndroidJUnit4::class)
class ImportReviewPagingInstrumentedTest {
    @Test
    fun theLoadMoreAffordanceAppendsEachPageExactlyOnce() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val log: (String) -> Unit = { line -> Log.i(TAG, line) }
        val fixture = ImportReviewPagingFixtureSupport().seed(instrumentation.targetContext, log)
        val pageSize = IMPORT_REVIEW_PAGING_PAGE_SIZE
        val candidates = fixture.candidateCount
        val pages = importReviewPagingPageCount(candidates)
        assertEquals("the seeded library must cross exactly three pages at the product page size", 3, pages)
        assertEquals("the prefix walk takes whole pages", candidates, pages * pageSize)
        val expectedAmounts = fixture.amountsMinor.map(::renderedAmount)
        val ui = AndroidScaleUi(instrumentation) {}

        ui.launch()
        ui.openMine()
        ui.click(IMPORT_HUB_ROW_TEXT)
        ui.await(COMPLETION_WAIT_MILLIS) { ui.has(IMPORT_SUBPAGE_MARKER) }
        awaitInitialPendingCount(ui, pageSize)
        log("pending first page rows=$pageSize")

        var pageLoads = 1
        var loaded = pageSize
        while (loaded < candidates) {
            val nextExpected = loaded + pageSize
            clickLoadMoreAtBottom(ui)
            awaitPageReadCompleted(ui)
            awaitPendingCount(ui, nextExpected)
            loaded = nextExpected
            pageLoads = loaded / pageSize
            log("pending page loaded pages=$pageLoads rows=$loaded")
        }
        assertEquals("every seeded candidate page must have loaded", candidates, loaded)
        assertEquals("the library must page in exactly three pages", pages, pageLoads)

        // Terminal empty page: the third page was full, so one more click reads past the end and
        // clears the cursor; the affordance must disappear while the title keeps the full count.
        clickLoadMoreAtBottom(ui)
        awaitPageReadCompleted(ui)
        awaitPendingCount(ui, candidates)
        assertEquals("the completion read must leave exactly the loaded library", candidates, loaded)
        log("pending completion affordancePresent=${ui.has(LOAD_MORE_TEXT)} rows=$candidates")

        // One prefix walk over the now-static list: return to the top, then record every rendered
        // row occurrence in visual order and prove the covered prefix at the end.
        scrollToFirstAmount(ui, expectedAmounts.first())
        val walked = walkPreviewRows(ui, candidates)
        assertEquals("the walk must cover every seeded candidate", candidates, walked.size)
        assertEquals("no seeded candidate may render twice", candidates, walked.distinct().size)
        assertEquals("the walk must return the review order's own rows", expectedAmounts, walked)
        assertEquals("the walk must have covered three pages", 3, pageLoads)
        runCatching { ui.resetAutomationCache() }
        assertTrue(
            "the tail row must remain rendered after the completion read",
            ui.has(expectedAmounts.last()),
        )
        assertFalse("a complete list must not render the 加载更多 affordance", ui.has(LOAD_MORE_TEXT))

        // The page boundaries, restated in this test's own terms.
        val pageOne = walked.take(pageSize)
        val pageTwo = walked.subList(pageSize, 2 * pageSize)
        val pageThree = walked.subList(2 * pageSize, candidates)
        assertEquals(
            "page 1 must be the ledger's first page in review order, row for row",
            expectedAmounts.take(pageSize),
            pageOne,
        )
        assertEquals(
            "the first load must append exactly the next page, in review order",
            expectedAmounts.subList(pageSize, 2 * pageSize),
            pageTwo,
        )
        assertEquals(
            "the last page must hold exactly the remaining rows, in review order",
            expectedAmounts.subList(2 * pageSize, candidates),
            pageThree,
        )
        assertTrue(
            "the appended page must not repeat any row page 1 already showed",
            pageTwo.intersect(pageOne.toSet()).isEmpty(),
        )
        assertTrue(
            "the last page must not repeat any row the first two pages already showed",
            pageThree.intersect(walked.take(2 * pageSize).toSet()).isEmpty(),
        )
        log("pages=1..3 sizes=${pageOne.size}/${pageTwo.size}/${pageThree.size} loads=$pageLoads rows=${walked.size}")
    }

    private fun pendingCountText(count: Int): String = "待确认明细（$count）"

    /**
     * Waits until the pending header names [count]. The dark import sub-page stacks its
     * bill-intake card above the pending header in the LazyColumn, so the header can sit
     * below the initial viewport, be disposed after an accidental scroll past it, or still
     * be loading while the first async page read lands. Sweep down a few steps, then back
     * toward the top, re-checking with a forced cache reset after every step and pausing
     * briefly when a step moves nothing so the async load can settle instead of spending
     * the budget in a tight loop.
     */
    private fun awaitInitialPendingCount(
        ui: AndroidScaleUi,
        count: Int,
        timeoutMillis: Long = COMPLETION_WAIT_MILLIS,
    ) {
        val header = pendingCountText(count)
        val deadline = SystemClock.elapsedRealtime() + timeoutMillis
        var steps = 0
        var forward = true
        var legSteps = 0
        while (SystemClock.elapsedRealtime() < deadline) {
            if (ui.has(header)) return
            steps++
            legSteps++
            val semanticMoved = semanticScrollBatch(ui, forward = forward, steps = 1, settleAfter = false)
            runCatching { ui.resetAutomationCache() }
            if (ui.has(header)) return
            if (semanticMoved) {
                pauseWithin(deadline, 60)
            } else {
                val gestureMoved = inputScrollGesture(ui, forward = forward, fraction = 0.5f)
                runCatching { ui.resetAutomationCache() }
                if (ui.has(header)) return
                pauseWithin(deadline, if (gestureMoved) 60 else 160)
            }
            if (legSteps >= INITIAL_SWEEP_STEPS) {
                legSteps = 0
                forward = !forward
            }
        }
        error(
            "initial pending header [$header] was not reached within ${timeoutMillis}ms after $steps seek steps; " +
                "visible=${ui.visibleTexts(ui.root()).take(12)}",
        )
    }

    /**
     * Waits for the click's asynchronous keyset read to land. Once a next page is appended the
     * footer is pushed off screen and disposed; on the terminal empty read the cursor clears and
     * the footer is removed. Either way the footer's two labels leave the accessibility tree only
     * after the read has completed.
     */
    private fun awaitPageReadCompleted(ui: AndroidScaleUi) {
        ui.await(COMPLETION_WAIT_MILLIS) { !ui.has(LOAD_MORE_TEXT) && !ui.has(LOADING_MORE_TEXT) }
    }

    /**
     * Waits until the pending header names [expected]. A lazy list disposes the off-screen header,
     * so the viewport is returned to the top between checks through the container's own semantic
     * scroll actions (scroll-to-position when exposed, otherwise one page back per pass), falling
     * back to a bounded backward gesture when no semantic action is available.
     */
    private fun awaitPendingCount(
        ui: AndroidScaleUi,
        expected: Int,
        timeoutMillis: Long = COMPLETION_WAIT_MILLIS,
    ) {
        val header = pendingCountText(expected)
        val deadline = SystemClock.elapsedRealtime() + timeoutMillis
        var steps = 0
        while (SystemClock.elapsedRealtime() < deadline) {
            if (ui.has(header)) return
            steps++
            val semanticMoved = semanticScrollBatch(ui, forward = false)
            runCatching { ui.resetAutomationCache() }
            if (ui.has(header)) return
            if (semanticMoved) {
                SystemClock.sleep(60)
            } else {
                runCatching { ui.scroll(forward = false, fraction = 0.8f) }
                runCatching { ui.resetAutomationCache() }
                SystemClock.sleep(120)
            }
        }
        error(
            "pending page did not reach [$header] within ${timeoutMillis}ms after $steps seek steps; " +
                "visible=${ui.visibleTexts(ui.root()).take(12)}",
        )
    }

    /**
     * Drives several semantic page scrolls through the scroll container's own accessibility
     * action, then settles once. Extra actions at the list edge are harmless no-ops, so a batch
     * can never overshoot a clamped end.
     */
    private fun semanticScrollBatch(
        ui: AndroidScaleUi,
        forward: Boolean,
        steps: Int = 4,
        settleAfter: Boolean = true,
    ): Boolean {
        val container = runCatching { ui.scrollable() }.getOrNull() ?: return false
        val action =
            if (forward) {
                AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            } else {
                AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            }
        if (container.actionList.none { it.id == action }) return false
        var moved = false
        repeat(steps) {
            if (!container.performAction(action)) return moved
            moved = true
        }
        if (moved && settleAfter) ui.settle()
        return moved
    }

    /**
     * One drag gesture over the scroll container's bounds, injected directly so it never calls
     * `ui.settle()` (whose 180s budget exceeds the sweep deadline). The caller handles cache
     * refresh and a bounded pause; this helper only injects and releases the gesture.
     */
    private fun inputScrollGesture(
        ui: AndroidScaleUi,
        forward: Boolean,
        fraction: Float = 0.5f,
    ): Boolean {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val container = runCatching { ui.scrollable() }.getOrNull() ?: return false
        val bounds = Rect().also(container::getBoundsInScreen)
        if (bounds.width() <= 0 || bounds.height() <= 100) return false
        val distance = bounds.height() * fraction
        val center = bounds.centerY().toFloat()
        val start = center + (if (forward) distance / 2 else -distance / 2)
        val finish = center - (if (forward) distance / 2 else -distance / 2)
        val down = SystemClock.uptimeMillis()
        val x = bounds.centerX().toFloat()
        var pressed = false
        var released = false
        try {
            for (step in 0..12) {
                val action = if (step == 0) MotionEvent.ACTION_DOWN else MotionEvent.ACTION_MOVE
                val event =
                    MotionEvent.obtain(down, down + step * 15, action, x, start + (finish - start) * step / 12, 0).apply {
                        source = InputDevice.SOURCE_TOUCHSCREEN
                    }
                val injected =
                    try {
                        automation.injectInputEvent(event, true)
                    } finally {
                        event.recycle()
                    }
                if (!injected) return pressed
                pressed = true
            }
            val up =
                MotionEvent.obtain(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, finish, 0).apply {
                    source = InputDevice.SOURCE_TOUCHSCREEN
                }
            released =
                try {
                    automation.injectInputEvent(up, true)
                } finally {
                    up.recycle()
                }
            return released
        } finally {
            if (pressed && !released) {
                val up =
                    MotionEvent.obtain(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, finish, 0).apply {
                        source = InputDevice.SOURCE_TOUCHSCREEN
                    }
                try {
                    runCatching { automation.injectInputEvent(up, true) }
                } finally {
                    up.recycle()
                }
            }
        }
    }

    /** Sleeps at most [millis], never past [deadline]. */
    private fun pauseWithin(
        deadline: Long,
        millis: Long,
    ) {
        val remaining = deadline - SystemClock.elapsedRealtime()
        if (remaining > 0) SystemClock.sleep(minOf(millis, remaining))
    }

    /** Scrolls forward to the footer affordance and clicks it. */
    private fun clickLoadMoreAtBottom(ui: AndroidScaleUi) {
        var scans = 0
        while (scans < SCROLL_REVEAL_ATTEMPTS) {
            if (ui.has(LOAD_MORE_TEXT)) {
                ui.click(LOAD_MORE_TEXT)
                return
            }
            scans++
            if (semanticScrollBatch(ui, forward = true)) {
                runCatching { ui.resetAutomationCache() }
            } else {
                val moved = runCatching { ui.scroll(forward = true, fraction = 0.8f) }.isSuccess
                if (!moved) SystemClock.sleep(160)
            }
        }
        error("the [$LOAD_MORE_TEXT] affordance was not reachable after $scans scrolls")
    }

    /** Returns to the top and brings the first candidate row's amount into the leading position. */
    private fun scrollToFirstAmount(
        ui: AndroidScaleUi,
        firstRowAmount: String,
    ) {
        runCatching { ui.seekBackToTop(IMPORT_SUBPAGE_TOP_MARKER, maxSteps = 80, stride = 0.6f) }
        runCatching { ui.resetAutomationCache() }
        if (visibleAmounts(ui).firstOrNull() == firstRowAmount) return
        repeat(SCROLL_REVEAL_ATTEMPTS) {
            val amounts = visibleAmounts(ui)
            if (amounts.firstOrNull() == firstRowAmount) return
            val forward = amounts.isEmpty() || firstRowAmount !in amounts
            runCatching { ui.scroll(forward = forward, fraction = if (forward) 0.35f else 0.2f) }
            SystemClock.sleep(80)
            runCatching { ui.resetAutomationCache() }
        }
        error(
            "could not bring the first pending amount [$firstRowAmount] to the leading position; " +
                "visibleHead=${visibleAmounts(ui).take(3)}",
        )
    }

    /**
     * Walks the static pending list top-down in small strides, merging each visible window into the
     * collected sequence by its unique contiguous overlap (amounts are unique per fixture, so the
     * overlap length is unambiguous). Forward steps inject a 0.55-viewport non-settling gesture
     * and fall back to the scroll container's own semantic action only when the gesture is refused;
     * a window with no row already seen means the scroll jumped over a gap, so it backtracks with a
     * 0.35-viewport backward gesture instead of accepting an incomplete traversal. The walk is bounded
     * by [timeoutMillis] and [WALK_SCAN_LIMIT].
     */
    private fun walkPreviewRows(
        ui: AndroidScaleUi,
        targetRows: Int,
        timeoutMillis: Long = 480_000L,
    ): List<String> {
        val collected = ArrayList<String>()
        val seen = HashSet<String>()
        var previousWindow = emptyList<String>()
        var stationary = 0
        var retries = 0
        var scans = 0
        val deadline = SystemClock.elapsedRealtime() + timeoutMillis
        runCatching { ui.resetAutomationCache() }
        while (collected.size < targetRows &&
            scans < WALK_SCAN_LIMIT &&
            SystemClock.elapsedRealtime() < deadline
        ) {
            scans++
            val window = visibleAmounts(ui)
            if (window.isEmpty()) {
                stationary++
                if (stationary >= 10) {
                    error(
                        "pending walk stalled at ${collected.size}/$targetRows rows: " +
                            "empty amount window on $stationary consecutive scans",
                    )
                }
                runCatching { ui.resetAutomationCache() }
                walkForwardStep(ui)
                continue
            }
            if (collected.isEmpty()) {
                collected.addAll(window)
                seen.addAll(window)
            } else if (window != previousWindow) {
                if (window.none { it in seen }) {
                    check(++retries <= 8) {
                        "traversal window jumped past the collected prefix " +
                            "(collected=${collected.size} window=${window.take(5)}..${window.takeLast(5)})"
                    }
                    walkBacktrackStep(ui)
                    continue
                }
                val maxK = minOf(window.size, collected.size)
                val matches =
                    (1..maxK).filter { k ->
                        collected.subList(collected.size - k, collected.size) == window.subList(0, k)
                    }
                if (matches.size == 1) {
                    val appended = window.drop(matches.single())
                    collected.addAll(appended)
                    seen.addAll(appended)
                } else {
                    val reason = if (matches.isEmpty()) "traversal window did not overlap" else "ambiguous traversal window"
                    check(++retries <= 8) {
                        "$reason (collected=${collected.size} window=${window.take(5)}..${window.takeLast(5)})"
                    }
                    walkBacktrackStep(ui)
                    continue
                }
            }
            retries = 0
            stationary = if (window == previousWindow) stationary + 1 else 0
            if (window == previousWindow) runCatching { ui.resetAutomationCache() }
            previousWindow = window
            if (collected.size >= targetRows) break
            if (stationary >= 10) {
                error("pending walk stalled at ${collected.size}/$targetRows rows without reaching the last expected row")
            }
            walkForwardStep(ui)
        }
        if (collected.size < targetRows) {
            val expired = SystemClock.elapsedRealtime() >= deadline
            error(
                "pending walk " +
                    (if (expired) "exceeded ${timeoutMillis}ms" else "hit the $WALK_SCAN_LIMIT scan limit") +
                    " at ${collected.size}/$targetRows rows after $scans scans; " +
                    "window=${previousWindow.take(5)}..${previousWindow.takeLast(5)}",
            )
        }
        return collected
    }

    /** One forward traversal step: a 0.55-viewport drag, with semantic scroll only as fallback. */
    private fun walkForwardStep(ui: AndroidScaleUi) {
        val moved = inputScrollGesture(ui, forward = true, fraction = 0.55f)
        if (!moved) semanticScrollBatch(ui, forward = true, steps = 1, settleAfter = false)
        SystemClock.sleep(80)
    }

    /** Backtracks a jumped-over gap with a short non-settling backward drag (semantic as fallback). */
    private fun walkBacktrackStep(ui: AndroidScaleUi) {
        val moved = inputScrollGesture(ui, forward = false, fraction = 0.35f)
        if (!moved) semanticScrollBatch(ui, forward = false, steps = 1, settleAfter = false)
        SystemClock.sleep(80)
    }
}

/** Every visible candidate amount in visual top-to-bottom order. */
private fun visibleAmounts(ui: AndroidScaleUi): List<String> {
    val rect = Rect()
    val ordered = ArrayList<Pair<Int, String>>()
    for (node in ui.nodes(ui.root())) {
        if (!node.isVisibleToUser) continue
        val text = node.text?.toString() ?: continue
        if (!AMOUNT_TEXT_REGEX.matches(text)) continue
        node.getBoundsInScreen(rect)
        if (rect.height() <= 0) continue
        ordered += rect.top to text
    }
    return ordered.sortedWith(compareBy({ it.first }, { it.second })).map { it.second }
}

/**
 * The rendered amount of one exact minor-unit value in the dark preview's signed format — the
 * fixture's direction token is out, so every candidate amount carries a leading `-`; integer
 * arithmetic only, an amount never passes through a floating-point type.
 */
private fun renderedAmount(amountMinor: Long): String = "-" + (amountMinor / 100).toString() + "." + (amountMinor % 100).toString().padStart(2, '0') + " CNY"
