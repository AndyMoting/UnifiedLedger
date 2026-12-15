package com.unifiedledger.android

import android.graphics.Rect
import android.os.Bundle
import android.util.Log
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

/** D-376 三步 HIG 导入：入口页的格式区标记、已导入账单面板与自助会话行文案。 */
private const val IMPORT_ENTRY_MARKER = "选择账单文件"
private const val IMPORTED_BILLS_PANEL = "已导入的账单"

/**
 * The paging fixture writes no `import_session` header (only real intake source rows), so the
 * management list renders it as a header-less row: the unknown format/time line and the known
 * source-row count line. The old 「会话 <inputRef>」 handle line is no longer rendered.
 */
private const val SESSION_ROW_FORMAT_LINE = "账单 · 时间未解析 导入"
private val SESSION_ROW_COUNT_LINE = "已知 $IMPORT_REVIEW_PAGING_CANDIDATES 行 · 已入账 0 笔"

/** HIG 明细预览页的下一页触发词（`HigImportPreviewScreen.kt` 的 `HIG_IMPORT_PREVIEW_LOAD_MORE`）。 */
private const val LOAD_MORE_TEXT = "加载更多明细"

/** HIG 明细预览页标题：「共 N 笔明细」（A3：整个分页过程恒定为总笔数）。 */
private val PREVIEW_TITLE_REGEX = Regex("^共 (\\d+) 笔明细$")

/** A3: 未加载完时的副标题「已加载 N / M 笔 · 已选 K 笔」——分页步进的观测量。 */
private val PREVIEW_LOADED_PROGRESS_REGEX = Regex("^已加载 (\\d+) / (\\d+) 笔 · 已选 \\d+ 笔$")

/** 一行候选金额的精确文本（`importCandidateAmountText`：整数部分 + 两位小数 + 币种代码）。 */
private val AMOUNT_TEXT_REGEX = Regex("^[0-9]+\\.[0-9]{2} CNY$")

/**
 * The bound on one page read's visible effect. The near-bottom footer issues one asynchronous
 * keyset read (`requestMoreImportReview` → `querySessionPage(cursor)` → `AppendImportReviewPage`),
 * so the next page is awaited instead of being asserted in the same frame. The bound matches the
 * harness's own page-load wait (`AndroidScaleUi` `PAGE_LOAD_TIMEOUT_MS`, 60s), so a legitimate page
 * read on this 150-row library cannot outlast it.
 */
private const val COMPLETION_WAIT_MILLIS = 60_000L

/** The review list's read-failure banner (`P503ImportReviewPresentation.importReviewNoticeText`). */
private const val REVIEW_READ_FAILED_TEXT = "导入清单读取失败；以下保留上一次成功加载的清单，可重新刷新。"

/** Bounded scroll budget for the backward trip to the list top and the stationary bottom verdicts. */
private const val SCROLL_TO_TOP_ATTEMPTS = 250
private const val PAGE_REVEAL_SCROLL_ATTEMPTS = 240
private const val WALK_SCAN_LIMIT = 4000

/**
 * The 加载更多 page-crossing contract of the HIG import preview list, measured on the rendered list
 * at a three-page size (150 candidates at `IMPORT_REVIEW_PAGE_SIZE = 50L`, `P503App.kt`).
 *
 * WHY THIS CASE EXISTS. The list renders ONE page of candidates and reaches rows 51+ only through
 * the next-page read behind the 加载更多明细 footer (`HigImportPreviewScreen.kt`, wired
 * `onLoadMore = ::requestMoreImportReview`, `P503App.kt`, which reads ONE keyset page at the stored
 * cursor). This case crosses two page boundaries and then reads the completion state.
 *
 * D-376 navigation (Android is always HIG): the drawer's 导入账单 opens the three-step entry page;
 * the seeded session is reached through the collapsible 已导入的账单 panel's header-less session row
 * (`账单 · 时间未解析 导入` / `已知 150 行 · 已入账 0 笔`), which lands on step 2's preview
 * list. The old P8 「刷新清单」 title bar and 「加载更多导入候选」 button were replaced by the HIG
 * preview's near-bottom 「加载更多明细」 footer; the page-count title 「共 N 笔明细」 is the observable
 * growth signal.
 *
 * HOW THE WALK READS THE SEAM. Page one is awaited at 50 rows; scrolling to the bottom brings the
 * footer into composition and triggers the next-page read, and each growth is awaited until the
 * loaded title reaches 150. A final parked footer read returns no rows and a null cursor, so the
 * affordance disappears. The viewport then returns to the top once and walks the now-static list,
 * proving the covered prefix against the expected rows exactly once, in order, at the end.
 * [pageLoads] records how many next-page reads landed.
 *
 * WHAT IT PROVES, page by page, in the rendered list's own terms:
 *  - the walk covers exactly the seeded library: three pages, every row once and in review order;
 *  - page 1 holds exactly the ledger's first 50 candidates; page 2 exactly the next 50; page 3
 *    exactly the remaining 50, each asserted against the expected slice and set-disjoint from the
 *    pages already shown (no duplicate, no gap — not merely "more rows appeared");
 *  - the completion read appends nothing and reports completion honestly: after page 3 the cursor is
 *    still non-null (a full page was returned), so one more near-bottom read is issued; that read
 *    returns no row and a null cursor (`SqlDelightImportReviewReadAdapter.loadImportReviewPage`), so
 *    the affordance disappears and no row was appended after the last expected one. The
 *    disappearance is AWAITED, not asserted inline.
 *
 * HOW ROWS ARE IDENTIFIED. Never by index: each row's rendered amount text is unique by fixture
 * construction (`fixture.amountsMinor`), so the collected amount sequence is compared row for row.
 *
 * SEEDING. [ImportReviewPagingFixtureSupport] (sibling of [ImportScaleDuplicateFixtureSupport],
 * whose layout resolver, catalog bootstrap, real [com.unifiedledger.application.ExecuteImportIntake]
 * path and publication discipline it reuses) builds the library through the real intake and
 * publishes it into generation 1 before this process opens the app. That guard is why this class must
 * not share its process with an earlier case that launched `MainActivity`: the fixture refuses to
 * replace a database another handle holds.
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
        ui.openImportViaDrawer()
        ui.await { ui.has(IMPORT_ENTRY_MARKER) }

        // ---- D-376: entry -> the imported-bills panel -> the seeded session -> step 2 preview
        revealTarget(ui, IMPORTED_BILLS_PANEL)
        ui.click(IMPORTED_BILLS_PANEL)
        revealTarget(ui, SESSION_ROW_FORMAT_LINE)
        assertTrue("the header-less session row must state its known source-row count", ui.has(SESSION_ROW_COUNT_LINE))
        ui.click(SESSION_ROW_FORMAT_LINE)
        ui.await(COMPLETION_WAIT_MILLIS) { loadedRowCount(ui) == pageSize }
        assertEquals("A3: the preview title must state the session total from the first page", candidates, previewTitleCount(ui))
        log("preview first page rows=${loadedRowCount(ui)} pageSize=$pageSize")

        // ---- load every page through the near-bottom footer read, observing each growth
        var pageLoads = 1
        var loaded = loadedRowCount(ui) ?: error("the preview title exposes no loaded row count")
        var pageScrollScans = 0
        while (loaded < candidates) {
            val observed = loadedRowCount(ui)
            if (observed != null && observed > loaded) {
                check(observed % pageSize == 0) {
                    "page growth must land whole pages, got $loaded -> $observed at page size $pageSize"
                }
                loaded = observed
                pageLoads = observed / pageSize
                assertEquals("A3: the preview title must stay constant while paging", candidates, previewTitleCount(ui))
                log("preview page loaded pages=$pageLoads rows=$observed")
                continue
            }
            check(pageScrollScans++ < PAGE_REVEAL_SCROLL_ATTEMPTS) {
                "paging stalled with $loaded/$candidates rows loaded after $pageScrollScans scrolls"
            }
            if (!ui.has(LOAD_MORE_TEXT)) {
                ui.scroll(forward = true, fraction = 0.6f)
                continue
            }
            val before = loaded
            val grew =
                runCatching {
                    ui.await(COMPLETION_WAIT_MILLIS) { (loadedRowCount(ui) ?: 0) > before }
                }.isSuccess
            check(grew) { "「$LOAD_MORE_TEXT」 did not append the next page (rows stayed $before)" }
            val after = loadedRowCount(ui) ?: error("the preview title exposes no loaded row count")
            check(after > before && after % pageSize == 0) {
                "page growth must land whole pages, got $before -> $after at page size $pageSize"
            }
            loaded = after
            pageLoads = after / pageSize
            assertEquals("A3: the preview title must stay constant while paging", candidates, previewTitleCount(ui))
            log("preview page loaded pages=$pageLoads rows=$after")
        }
        assertEquals("every seeded candidate page must have loaded", candidates, loaded)
        assertEquals("the library must page in exactly three pages", pages, pageLoads)

        // ---- the terminal state: the footer's completion read appends nothing and closes the cursor.
        // Bring the bottom into view so the near-bottom trigger issues its final read; a parked
        // viewport with the affordance already gone is the completed state.
        var revealAttempts = 0
        var stationary = 0
        while (!ui.has(LOAD_MORE_TEXT) && revealAttempts++ < PAGE_REVEAL_SCROLL_ATTEMPTS && stationary < 4) {
            val before = visibleFingerprint(ui)
            ui.scroll(forward = true, fraction = 0.6f)
            if (visibleFingerprint(ui) == before) stationary++ else stationary = 0
        }
        val affordanceGone =
            if (!ui.has(LOAD_MORE_TEXT)) {
                true
            } else {
                runCatching { ui.await(COMPLETION_WAIT_MILLIS) { !ui.has(LOAD_MORE_TEXT) } }.isSuccess
            }
        if (!affordanceGone) {
            runCatching { scrollToTop(ui, expectedAmounts.first()) }
            val readFailureBanner = ui.has(REVIEW_READ_FAILED_TEXT)
            error(
                "the next-page affordance must disappear within $COMPLETION_WAIT_MILLIS ms of the completion read " +
                    "(a null cursor is the completion state); observed affordancePresent=${ui.has(LOAD_MORE_TEXT)}, " +
                    "rows=${loadedRowCount(ui)}, readFailureBanner=$readFailureBanner",
            )
        }
        assertEquals("the completion read must leave exactly the loaded library", candidates, loadedRowCount(ui))
        assertEquals("A3: after full load the title must still show the session total", candidates, previewTitleCount(ui))
        log("preview completion affordancePresent=${ui.has(LOAD_MORE_TEXT)} rows=${loadedRowCount(ui)}")

        // ---- one prefix walk over the now-static list: return to the top once, then record every
        // rendered row occurrence in visual order and prove the covered prefix at the end.
        scrollToTop(ui, expectedAmounts.first())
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
        assertFalse("a complete list must not render the 加载更多明细 affordance", ui.has(LOAD_MORE_TEXT))

        // ---- the page boundaries, restated in this test's own terms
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
}

/**
 * Brings [text] on screen without assuming a scrollable viewport exists: the entry page can fit
 * entirely on screen (or still be recomposing/loading its async session list), in which case
 * [AndroidScaleUi.seek] would fail with `scroll container absent`. Direct visibility returns at
 * once; otherwise scroll only while a scrollable container exists, observing briefly while the
 * viewport is unscrollable.
 */
private fun revealTarget(
    ui: AndroidScaleUi,
    text: String,
    maxScrolls: Int = 20,
) {
    repeat(maxScrolls) {
        if (ui.has(text, prefix = true)) return
        val scrolled =
            runCatching {
                ui.scroll(forward = true, fraction = 0.6f)
                true
            }.getOrDefault(false)
        if (!scrolled) {
            if (runCatching { ui.await(1_000) { ui.has(text, prefix = true) } }.isSuccess) return
        }
    }
    ui.await(30_000) { ui.has(text, prefix = true) }
}

/** A3: the preview title's total candidate count, or null when it is not rendered. */
private fun previewTitleCount(ui: AndroidScaleUi): Int? =
    ui
        .visibleTexts(ui.root())
        .firstNotNullOfOrNull { text ->
            PREVIEW_TITLE_REGEX
                .matchEntire(text)
                ?.groupValues
                ?.get(1)
                ?.toIntOrNull()
        }

/**
 * The preview list's loaded row count: A3 moved the per-page growth signal to the subtitle
 * 「已加载 N / M 笔 · 已选 K 笔」 while more pages remain; once everything is loaded the
 * subtitle returns to 「已选 K 笔」 and the constant title equals the loaded count.
 */
private fun loadedRowCount(ui: AndroidScaleUi): Int? {
    val texts = ui.visibleTexts(ui.root())
    val progress =
        texts.firstNotNullOfOrNull { text ->
            PREVIEW_LOADED_PROGRESS_REGEX
                .matchEntire(text)
                ?.groupValues
                ?.get(1)
                ?.toIntOrNull()
        }
    if (progress != null) return progress
    return previewTitleCount(ui)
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

/** A stable viewport fingerprint: visible texts with their top offsets. */
private fun visibleFingerprint(ui: AndroidScaleUi): String {
    val rect = Rect()
    return ui
        .nodes(ui.root())
        .filter { it.isVisibleToUser }
        .joinToString("|") { node ->
            node.getBoundsInScreen(rect)
            "${node.text}:${rect.top}"
        }
}

/** Scrolls the preview list back to its top until [firstRowAmount] is the leading visible row. */
private fun scrollToTop(
    ui: AndroidScaleUi,
    firstRowAmount: String,
) {
    runCatching { ui.resetAutomationCache() }
    if (visibleAmounts(ui).firstOrNull() == firstRowAmount) return
    val initialContainer = ui.scrollable()
    if (initialContainer.actionList.any { it.id == AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_TO_POSITION.id }) {
        val args = Bundle().apply { putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_ROW_INT, 0) }
        if (initialContainer.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_TO_POSITION.id, args)) {
            ui.settle()
            runCatching { ui.resetAutomationCache() }
            if (visibleAmounts(ui).firstOrNull() == firstRowAmount) return
        }
    }
    var previousAmounts = visibleAmounts(ui)
    var semanticStalls = 0
    var totalStalls = 0
    repeat(SCROLL_TO_TOP_ATTEMPTS) {
        val container = ui.scrollable()
        val canSemanticBack =
            semanticStalls < 2 &&
                container.actionList.any { it.id == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD }
        val movedBySemantic =
            if (canSemanticBack && container.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) {
                ui.settle()
                runCatching { ui.resetAutomationCache() }
                true
            } else {
                false
            }
        var currentAmounts = visibleAmounts(ui)
        if (currentAmounts.firstOrNull() == firstRowAmount) {
            ui.scroll(forward = false, fraction = 0.15f)
            runCatching { ui.resetAutomationCache() }
            return
        }
        val semanticProgressed = movedBySemantic && currentAmounts != previousAmounts
        if (semanticProgressed) {
            semanticStalls = 0
            totalStalls = 0
            previousAmounts = currentAmounts
            return@repeat
        }
        if (movedBySemantic) {
            semanticStalls++
            if (semanticStalls < 2) {
                previousAmounts = currentAmounts
                return@repeat
            }
        }
        runCatching { ui.resetAutomationCache() }
        ui.scroll(forward = false, fraction = 0.6f)
        runCatching { ui.resetAutomationCache() }
        currentAmounts = visibleAmounts(ui)
        if (currentAmounts.firstOrNull() == firstRowAmount) {
            ui.scroll(forward = false, fraction = 0.15f)
            runCatching { ui.resetAutomationCache() }
            return
        }
        if (currentAmounts == previousAmounts) {
            totalStalls++
            if (totalStalls >= 12) {
                val stalledContainer = runCatching { ui.scrollable() }.getOrNull()
                val bounds = Rect().also { rect -> stalledContainer?.getBoundsInScreen(rect) }
                val actions = stalledContainer?.actionList?.map { it.id } ?: emptyList()
                error(
                    "preview list stalled while scrolling to top (firstRowAmount=$firstRowAmount, " +
                        "visibleAmounts=$currentAmounts, scrollableBounds=$bounds, actions=$actions)",
                )
            }
        } else {
            totalStalls = 0
            semanticStalls = 0
        }
        previousAmounts = currentAmounts
    }
    val finalAmounts = visibleAmounts(ui)
    val finalBounds = Rect().also { rect -> runCatching { ui.scrollable() }.getOrNull()?.getBoundsInScreen(rect) }
    error(
        "could not return the preview list to the top within $SCROLL_TO_TOP_ATTEMPTS scrolls " +
            "(firstRowAmount=$firstRowAmount, visibleCount=${finalAmounts.size}, " +
            "visibleHead=${finalAmounts.take(3)}, visibleTail=${finalAmounts.takeLast(3)}, scrollableBounds=$finalBounds)",
    )
}

/**
 * Walks the static preview list top-down in small strides, merging each visible window into the
 * collected sequence by its unique contiguous overlap (amounts are unique per fixture, so the
 * overlap length is unambiguous).
 */
private fun walkPreviewRows(
    ui: AndroidScaleUi,
    targetRows: Int,
): List<String> {
    val collected = ArrayList<String>()
    var previousWindow = emptyList<String>()
    var stationary = 0
    var retries = 0
    var scans = 0
    while (collected.size < targetRows && scans++ < WALK_SCAN_LIMIT) {
        val window = visibleAmounts(ui)
        if (window.isEmpty()) {
            ui.scroll(forward = true, fraction = 0.12f)
            continue
        }
        if (collected.isEmpty()) {
            collected.addAll(window)
        } else if (window != previousWindow) {
            val maxK = minOf(window.size, collected.size)
            val matches =
                (1..maxK).filter { k ->
                    collected.subList(collected.size - k, collected.size) == window.subList(0, k)
                }
            if (matches.size == 1) {
                collected.addAll(window.drop(matches.single()))
            } else {
                val reason = if (matches.isEmpty()) "traversal window did not overlap" else "ambiguous traversal window"
                check(++retries <= 8) {
                    "$reason (collected=${collected.size} window=${window.take(5)}..${window.takeLast(5)})"
                }
                ui.scroll(forward = false, fraction = 0.15f)
                continue
            }
        }
        retries = 0
        stationary = if (window == previousWindow) stationary + 1 else 0
        previousWindow = window
        if (collected.size >= targetRows) break
        if (stationary >= 1) {
            runCatching { ui.resetAutomationCache() }
        }
        if (stationary >= 10) {
            error("preview walk stalled at ${collected.size}/$targetRows rows without reaching the last expected row")
        }
        val stride = if (stationary >= 3) 0.35f else 0.25f
        ui.scroll(forward = true, fraction = stride)
    }
    return collected
}

/**
 * The rendered amount of one exact minor-unit value: integer arithmetic only — an amount never
 * passes through a floating-point type.
 */
private fun renderedAmount(amountMinor: Long): String = (amountMinor / 100).toString() + "." + (amountMinor % 100).toString().padStart(2, '0') + " CNY"
