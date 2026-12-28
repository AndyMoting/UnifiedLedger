package com.unifiedledger.android

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Instrumentation
import android.content.ComponentName
import android.content.Intent
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import org.json.JSONArray
import org.json.JSONObject
import java.util.ArrayDeque

/** The drawer row wait: the 导入账单 row composes only while the drawer is open, so this covers its entrance. */
private const val DRAWER_ROW_TIMEOUT_MS = 30_000L

/**
 * D-349: the product's review-list page size, `IMPORT_REVIEW_PAGE_SIZE = 50L`. One
 * 「加载更多明细」 click loads this many rows, so it is also the traversal prefix's page size:
 * D-352 loads `targetRows / this - 1` pages before the walk and proves the prefix once at the end.
 */
internal const val IMPORT_REVIEW_PAGE_ROWS = 50

/**
 * D-349/D-376: the preview list's next-page affordance (`加载更多明细`). It renders only
 * while the read cursor is non-null (`view.nextAfterCandidateId`), and its visible text is this
 * exact label, so the walk clicks the row itself.
 */
private const val LOAD_MORE_AFFORDANCE = "加载更多明细"

/** D-376: the preview page title shape: 「共 N 笔明细」. */
private val IMPORT_PREVIEW_TITLE_REGEX = Regex("^共 (\\d+) 笔明细$")

/**
 * D-349: one page load's wait. A page is one keyset read of [IMPORT_REVIEW_PAGE_ROWS] rows through
 * the production read path (`queryPage`), which the D-348 index made a
 * milliseconds-scale read; 60s is a load-composition ceiling, not a read-cost estimate.
 */
private const val PAGE_LOAD_TIMEOUT_MS = 60_000L

/** D-349: how many times one page may be asked for before the walk fails loudly. */
private const val PAGE_LOAD_ATTEMPTS = 3

/**
 * D-349: how many forward scrolls may be spent bringing the affordance into the viewport. D-352: the
 * load-then-walk shape starts each reveal at the top of the loaded slice instead of one row below the
 * walk's parked bottom, so the reveal crosses up to [IMPORT_REVIEW_PAGE_ROWS] rows instead of one and
 * is bounded in pages rather than in rows. The 0.6 stride is safe because the loop re-checks
 * `has(LOAD_MORE_AFFORDANCE)` before every step and one step spans ~7 rows against a ~12-row
 * viewport, so no single step can carry the affordance through the viewport unseen — NOT because of
 * where the affordance sits: `P503ImportReviewPresentation.kt:1484-1506` renders `BatchConfirmButton`,
 * the batch-result block and the unknown-check items AFTER `LoadMore`. It reads no row, so D-217's
 * 0.12 collection stride (fitted to reading rows between samples) does not apply here, and [seek]
 * already walks to a target text at the default 0.6. A miss is loud, never silent: the final `check`
 * names the step count. 24 steps at ~7 rows each is ~3.5 pages.
 */
private const val PAGE_REVEAL_SCROLLS = 24

/**
 * D-352/D-354: rows one return-trip gesture is expected to cross, re-derived from the only measured
 * 0.6-stride rate this list has — the reveal of the paging case, which crossed a whole 50-row page in
 * 12 and 17 steps (≈4.2 and ≈3 rows per gesture; the extra steps are the client tree's ~5-sample lag
 * being paid inside the loop), so 3 is the observed floor and the tree lag applies to the return trip
 * too. [collectTraversal] bounds the trip at twice the rows that implies: 600 / 3 × 2 = 400 steps.
 * The D-354 semantic fallback never needs more — one ACTION_SCROLL_BACKWARD covers a viewport (≈12
 * rows) — so it cannot exceed this bound either.
 */
private const val SEEK_TOP_ROWS_PER_SCROLL = 3

/** D-354: how much of each before/after visible-text sample the return trip's per-step line quotes. */
private const val SEEK_TRACE_CHARS = 60

/**
 * D-355: how long one return-trip channel's move may take to show up in the client tree. The tree
 * lags gestures by ~5 samples (D-217 round 15), so the budget is ~5 polls of [SEEK_MOVE_POLL_MS].
 */
private const val SEEK_MOVE_TIMEOUT_MS = 1_500L

/** D-355: the gap between two movement polls; one lag sample. */
private const val SEEK_MOVE_POLL_MS = 200L

/**
 * D-351: how many difference entries a seam mismatch echoes per direction. The full sorted lists
 * travel in the payload regardless, so this caps the duplicate echo, not the evidence.
 */
private const val SEAM_DIAGNOSTIC_LIMIT = 60

/** D-351: how much of one signature a logcat line or a failure message quotes. */
private const val SEAM_DIAGNOSTIC_CHARS = 48

/** Fresh semantic nodes only; gesture geometry comes from the current scroll container. */
internal class AndroidScaleUi(
    private val instrumentation: Instrumentation,
    private val tick: () -> Unit,
) {
    private val automation get() = instrumentation.uiAutomation
    private val target = "com.unifiedledger.android"

    /**
     * D-208 shared rate limiter: the one stamp every forced reset updates (the
     * init re-assert below, the await periodic reset, and the miss-triggered
     * resets in [findNode] and [scrollable]), so the 30s periodic interval and
     * the 5s miss interval bound one shared reset stream and cannot compound.
     */
    private var lastResetElapsedMs: Long

    /**
     * D-344: how many scrolls the accessibility action served because gesture injection was
     * refused. Evidence only — the chain reads it to tell "the harness fell back" from "the
     * harness drove real gestures", which is the difference between a trustworthy and a
     * suspicious pass on the traversal stage.
     *
     * D-354: it also counts the return trip's ineffective-gesture fallback
     * ([scrollByAccessibilityAction]), so a nonzero reading means "an accessibility action served a
     * scroll" — injection refused, or a backward gesture that moved nothing.
     */
    var scrollActionFallbacks: Int = 0
        private set

    /** D-349: how many prefix pages the last [collectTraversal] loaded — D-352 loads them all before the walk. */
    var traversalPages: Int = 0
        private set

    /** D-349: how many 「加载更多明细」 clicks the last [collectTraversal] issued. Evidence only. */
    var traversalPageClicks: Int = 0
        private set

    init {
        setServiceInfo()
        lastResetElapsedMs = SystemClock.elapsedRealtime()
    }

    /**
     * D-204 observer repair (test facility only; criteria, product code and the
     * 41-case instrumented list are untouched). The in-process UiAutomation
     * reads every a11y tree through its client-side AccessibilityCache, whose
     * only runtime invalidation is an event delivered to this connection
     * (IAccessibilityServiceClientWrapper.onAccessibilityEvent delegates to the
     * cache before the serviceWantsEvent gate,
     * AccessibilityService.java:2989-3000; eviction and clear paths in
     * AccessibilityCache.java:262-305, android-36.1), while node and window
     * queries are cache-first with no expiry (node lookup
     * AccessibilityInteractionClient.java:604-630; window list
     * AccessibilityInteractionClient.java:490-533, reached from
     * UiAutomation.java:880-890). A connection whose event delivery stalls
     * therefore serves the same stale startup tree indefinitely -- the D-203
     * signature. That client-side feed is unconditional, so this process cannot
     * filter its own cache stream; delivery breadth is fixed by the platform
     * registration, which sets eventTypes=TYPES_ALL_MASK
     * (UiAutomationConnection.java:674-675). The setServiceInfo call below
     * replaces the whole info in one call after clearing the client cache once
     * (UiAutomation.java:839-855), so re-asserting TYPES_ALL_MASK keeps this
     * flag edit from narrowing the registered delivery surface, preserving the
     * documented critical-event contract
     * (AccessibilityCache.CACHE_CRITICAL_EVENTS_MASK, AccessibilityCache.java:61-72).
     * It is defense in depth: whether the stall was a narrowed surface or
     * another delivery failure cannot be decided from client-side sources (the
     * enforcement point is in AMS, not in this source tree), so the absence
     * re-read in [findNode] stays as the bounded second layer.
     */
    private fun setServiceInfo() {
        automation.serviceInfo =
            automation.serviceInfo.apply {
                flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
                eventTypes = AccessibilityEvent.TYPES_ALL_MASK
            }
    }

    fun launch(
        onPoll: (() -> Unit)? = null,
        diagnostic: AndroidScaleObserverDiagWriter? = null,
    ) {
        instrumentation.targetContext.startActivity(Intent.makeMainActivity(ComponentName(target, "$target.MainActivity")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        await(onPoll = onPoll, diagnostic = diagnostic) { LedgerReadyCopy.PREFIXES.any { prefix -> has(prefix, prefix = true) } }
    }

    fun root(): AccessibilityNodeInfo? = automation.windows.mapNotNull { it.root }.firstOrNull { it.packageName?.toString() == target }

    /** Every target-package root, not just the first one: multi-window ambiguity stays observable. */
    fun targetRoots(): List<AccessibilityNodeInfo> = automation.windows.mapNotNull { it.root }.filter { it.packageName?.toString() == target }

    /** Raw window snapshot; capping with a truncation flag is the caller's bound concern. */
    fun windowInfos(): List<AndroidColdstartForensics.WindowInfo> =
        automation.windows.map { window ->
            AndroidColdstartForensics.WindowInfo(
                id = window.id,
                type = window.type,
                active = window.isActive,
                focused = window.isFocused,
                rootPackage = window.root?.packageName?.toString(),
            )
        }

    fun visibleTexts(root: AccessibilityNodeInfo?): List<String> = nodes(root).filter { it.isVisibleToUser }.flatMap { listOfNotNull(it.text?.toString(), it.contentDescription?.toString()) }

    private fun hasImportPreviewTitle(): Boolean = visibleTexts(root()).any { IMPORT_PREVIEW_TITLE_REGEX.matches(it) }

    fun visibleNodeCount(root: AccessibilityNodeInfo?): Int = nodes(root).count { it.isVisibleToUser }

    fun nodes(root: AccessibilityNodeInfo?): List<AccessibilityNodeInfo> {
        if (root == null) return emptyList()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        val result = ArrayList<AccessibilityNodeInfo>()
        queue += root
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            result += node
            repeat(node.childCount) { node.getChild(it)?.let(queue::add) }
        }
        return result
    }

    fun labels(node: AccessibilityNodeInfo): List<String> = nodes(node).flatMap { listOfNotNull(it.text?.toString(), it.contentDescription?.toString()) }

    /**
     * Semantic presence test: true when [findNode] locates a matching node, with
     * that helper's cached-hit / refresh-on-miss rule. A miss can now also
     * trigger one bounded, rate-limited forced cache reset (the D-208 third
     * layer) before the final false is returned.
     */
    fun has(
        text: String,
        prefix: Boolean = false,
    ): Boolean = findNode { candidate -> matches(candidate, text, prefix) } != null

    /**
     * Content-description-only presence test: matches a visible node whose contentDescription is
     * exactly [description]. The B03 search entry is a dock orb labelled 搜索 while the search
     * sheet's own title is the text 搜索, so a text-or-description [has] cannot tell the two apart.
     */
    fun hasContentDescription(description: String): Boolean = findNode { candidate -> candidate.isVisibleToUser && candidate.contentDescription?.toString() == description } != null

    /**
     * Locates one node with the D-204 two-pass rule (test facility only): a hit is
     * served from the cached walk, and only a miss pays for one root re-read that
     * bypasses the cache. [AccessibilityNodeInfo.refresh] re-fetches the root with
     * `bypassCache=true` (AccessibilityNodeInfo.java:1339-1362, android-36.1) and
     * swaps in its current child ids, after which the walk is retried. The bound
     * is explicit: the re-read bypasses the cache for the root only -- each child
     * fetch still goes through the cache-first path (`getChild` ->
     * `findAccessibilityNodeInfoByAccessibilityId(..., false, ...)`,
     * AccessibilityNodeInfo.java:1452-1468) -- so a miss costs one extra
     * current-root read, not a cache-proof tree walk. Callers must not re-walk
     * [nodes] after this returns -- that walk could disagree with the refreshed
     * tree; this helper is the single source of the found node.
     *
     * D-208 adds a third, miss-triggered layer (evidence: run 37130347905 --
     * the saf_import stage failed in 825ms while the frame-buffer screenshot
     * showed the import screen fully rendered, the D-203 stale-cache signature
     * recurring outside the coldstart path): when both passes miss and the
     * shared limiter allows ([missResetDue] over the one stamp every reset
     * updates, [AndroidScaleObserverDiag.MISS_RESET_INTERVAL_MS]), one forced
     * reset clears the client cache once and one final cached walk -- over a
     * freshly fetched root, since the reset also invalidates the cached window
     * list -- returns whatever it finds. Containment is scoped precisely: the
     * reset itself (the setServiceInfo replacement) is fully contained and never
     * throws, while the post-reset walk carries the same exposure class as the
     * pre-existing pass-1/pass-2 walks -- no new failure class. A reset failure
     * is swallowed (findNode has no writer access; call sites that own a writer
     * record resets on their own paths) and the final walk's result is still
     * returned; the helper never ticks -- its callers own the deadline checks,
     * and the await predicates among them already tick.
     */
    private fun findNode(predicate: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        val root = root()
        nodes(root).firstOrNull(predicate)?.let { return it }
        if (root == null || !root.refresh()) return null
        nodes(root).firstOrNull(predicate)?.let { return it }
        if (!missResetDue(SystemClock.elapsedRealtime(), lastResetElapsedMs)) return null
        lastResetElapsedMs = SystemClock.elapsedRealtime()
        try {
            resetAutomationCache()
        } catch (ignored: Throwable) {
            // Contained by contract: findNode has no writer access, so the
            // failed reset is swallowed and the final walk still answers.
        }
        return nodes(root()).firstOrNull(predicate)
    }

    private fun matches(
        candidate: AccessibilityNodeInfo,
        text: String,
        prefix: Boolean,
    ): Boolean = candidate.isVisibleToUser && listOfNotNull(candidate.text?.toString(), candidate.contentDescription?.toString()).any { if (prefix) it.startsWith(text) else it == text }

    /**
     * D-205 cache-reset repair of the D-204 shortfall, plus its forced-reset
     * diagnostic; D-208 promotes the bounded periodic reset to every wait.
     * Test facility only: criteria, product code, scale and the 41-case
     * instrumented list are untouched.
     *
     * D-204 answered a miss with one root-only [AccessibilityNodeInfo.refresh]
     * (children stay cache-first) and a single TYPES_ALL_MASK re-assert at init,
     * which is too early to matter. Two further maximum rounds still read the
     * 8-node loading tree for the whole 180s wait while ULStartup timing and
     * frame-buffer screenshots proved Ready in ~3s: the client cache was filled
     * with the loading tree during the 0.6-3.5s load window and a stalled event
     * feed never invalidated it. [resetAutomationCache] re-runs the same
     * setServiceInfo() whose replacement clears the client AccessibilityCache
     * once (UiAutomation.java:839-855), so while the observer stays blind a
     * bounded, periodic reset forces queries to re-read the current window
     * state. The system-side cause of the stalled delivery stays unproven; this
     * is a client-side programmable forced invalidation, not a root-cause
     * claim, and it does not change the readiness criterion (the [LedgerReadyCopy] prefix set).
     *
     * Reset robustness (D-205 review): `UiAutomation.getServiceInfo` and
     * `setServiceInfo` are synchronous binder calls with no client-side
     * timeout. On a wedged accessibility connection they can block this thread
     * past the stage deadline; the client cannot bound that, and only the host
     * phase deadline (which kills the instrumentation process) ends the wait.
     * `tick()` therefore runs both immediately before and immediately after
     * the reset, so the latest runnable moment is deadline-checked and a binder
     * call that overran the deadline surfaces on the very next line; the call
     * itself cannot be interrupted. The interval is wide
     * (`AndroidScaleObserverDiag.CACHE_RESET_INTERVAL_MS`, 30s) to keep the
     * exposure small. Both the reset and the observation are contained: a
     * failure is recorded as a degraded entry and never replaces the wait's own
     * failure with a new throw.
     *
     * `onPoll` is a coldstart-only forensics hook: it runs after a passed tick,
     * must never call tick(), and stays null at every other call site.
     *
     * D-208 (evidence: run 37130347905 -- the 825ms saf_import failure while
     * the frame-buffer screenshot showed the import screen fully rendered,
     * i.e. business-stage waits were unprotected): the D-205 gate that mounted
     * the periodic reset only where a writer is attached is removed from the
     * reset itself. Every wait now performs the 30s bounded reset on the same
     * terms -- `tick()` immediately before and after the synchronous binder
     * call, rate-limited by the one shared `lastResetElapsedMs` stamp every
     * reset updates. The D-205 sentence "without one this loop performs no
     * reset" is superseded by D-208: `diagnostic` is recording-only. When a
     * writer is attached (the coldstart wait path) resets and observations are
     * recorded exactly as before; without one, a reset failure is swallowed
     * silently and no observation is recorded. No predicate, timeout or
     * product behavior changes.
     */
    fun await(
        timeout: Long = 180000,
        onPoll: (() -> Unit)? = null,
        diagnostic: AndroidScaleObserverDiagWriter? = null,
        predicate: () -> Boolean,
    ) {
        val end = SystemClock.elapsedRealtime() + timeout
        while (SystemClock.elapsedRealtime() < end) {
            tick()
            onPoll?.invoke()
            if (predicate()) return
            // Bounded forced invalidation for every wait (D-208): rate-limited
            // by the shared stamp, tick-bracketed exactly as D-205.
            val now = SystemClock.elapsedRealtime()
            if (scaleCacheResetDue(now, lastResetElapsedMs)) {
                lastResetElapsedMs = now
                tick()
                val reset = resetAutomationCacheSafely(diagnostic)
                // Re-check the deadline after the synchronous binder call
                // returns: the check cannot interrupt a wedged binder (only
                // the host phase deadline can), but it is the first moment
                // the loop is runnable again.
                tick()
                if (reset && diagnostic != null) {
                    try {
                        diagnostic.record(resetAutomationCacheObservation())
                    } catch (failure: Throwable) {
                        diagnostic.recordObservationFailure(SystemClock.elapsedRealtime(), failure)
                    }
                }
            }
            SystemClock.sleep(150)
        }
        error("UI condition deadline exceeded")
    }

    /**
     * Runs the forced reset and contains any failure.
     *
     * Returns true only when the reset itself succeeded, so the caller can tell
     * "reset failed" apart from "reset worked, observation failed" without
     * nesting their handlers. With a writer attached, a reset failure is
     * recorded as a degraded entry; without one (D-208: every wait performs
     * resets, not every wait has a writer) it is swallowed silently. The write
     * path catches its own failures too, so nothing can escape into the wait
     * loop.
     */
    private fun resetAutomationCacheSafely(diagnostic: AndroidScaleObserverDiagWriter?): Boolean =
        try {
            resetAutomationCache()
            true
        } catch (failure: Throwable) {
            // A reset failure must not replace the wait's own deadline failure
            // with a new exception: it is recorded where a writer exists and
            // the loop keeps waiting, exactly as it did before the reset
            // existed on this path.
            diagnostic?.recordResetFailure(SystemClock.elapsedRealtime(), failure)
            false
        }

    /**
     * Forced client-cache invalidation; see [await]. Deliberately a second call
     * site of the D-204 [setServiceInfo] so the flag/event-mask semantics cannot
     * drift between initial setup and the bounded reset. D-208 reuses it for the
     * miss-triggered resets in [findNode] and [scrollable] under the shared
     * limiter.
     */
    internal fun resetAutomationCache() {
        setServiceInfo()
    }

    /** One post-reset observation: the decisive evidence for the next attribution round. */
    private fun resetAutomationCacheObservation(): AndroidScaleObserverDiag.Entry =
        AndroidScaleObserverDiag.Entry(
            atMs = SystemClock.elapsedRealtime(),
            targetWindowIds = automation.windows.filter { it.root?.packageName?.toString() == target }.map { it.id },
            hasReadyTitle = LedgerReadyCopy.PREFIXES.any { has(it, prefix = true) },
            visibleTexts = targetRoots().firstOrNull()?.let(::visibleTexts).orEmpty(),
        )

    fun clickNode(node: AccessibilityNodeInfo) {
        var current: AccessibilityNodeInfo? = node
        repeat(7) {
            val candidate = current ?: error("no clickable ancestor")
            if (candidate.isEnabled && candidate.isVisibleToUser && candidate.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                SystemClock.sleep(180)
                return
            }
            current = candidate.parent
        }
        // D-217 fallback: the semantic click path can be refused on this
        // stack even for a visible, enabled row (the client tree exposes the
        // node but its clickable ancestor rejects ACTION_CLICK). Tap the
        // node's screen coordinates instead — the same target the semantic
        // path aimed at.
        val rect = bounds(node)
        check(rect.width() > 0 && rect.height() > 0) { "semantic click refused and node has no on-screen bounds" }
        val down = SystemClock.uptimeMillis()
        val events =
            listOf(
                MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, rect.exactCenterX(), rect.exactCenterY(), 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN },
                MotionEvent.obtain(down, down + 60, MotionEvent.ACTION_UP, rect.exactCenterX(), rect.exactCenterY(), 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN },
            )
        try {
            events.forEach { event ->
                check(automation.injectInputEvent(event, true)) { "coordinate tap injection refused" }
            }
        } finally {
            // Recycle the whole batch even when an injection throws, so a failed
            // tap cannot leak the remaining MotionEvents from the pool.
            events.forEach { it.recycle() }
        }
        SystemClock.sleep(180)
    }

    fun click(
        text: String,
        prefix: Boolean = false,
    ) {
        await { has(text, prefix) }
        val node = findNode { candidate -> matches(candidate, text, prefix) } ?: error("clickable target absent: $text")
        clickNode(node)
    }

    /**
     * Navigates to the import review screen through the product's own navigation
     * drawer -- the only in-app route since P8-00 (D-301) removed the bottom
     * navigation bar's import tab. The menu button is matched by its
     * contentDescription (the top bar's icon carries no text) and the drawer's
     * 导入账单 row by its exact text, which composes only while the drawer is
     * open, so the row await covers the drawer's entrance. `clickUntil` could
     * not express this two-step path: its one-click contract has no second
     * label to wait for, and the menu button's contentDescription does not
     * match its own effect.
     */
    fun openImportViaDrawer() {
        await { has("打开菜单") }
        val menu = findNode { candidate -> matches(candidate, "打开菜单", false) } ?: error("drawer menu button absent: 打开菜单")
        clickNode(menu)
        await(DRAWER_ROW_TIMEOUT_MS) { has("导入账单") }
        val row = findNode { candidate -> matches(candidate, "导入账单", false) } ?: error("drawer import row absent: 导入账单")
        clickNode(row)
    }

    /** Opens the dark shell's 「我的」 screen through the top-right avatar. */
    fun openMine() {
        await { has("我的") }
        val avatar = findNode { candidate -> matches(candidate, "我的", false) } ?: error("mine avatar absent: 我的")
        clickNode(avatar)
        await(DRAWER_ROW_TIMEOUT_MS) { has("账单导入") }
    }

    /**
     * Clicks [clickText] until the observable postcondition [effectText]
     * surfaces (bounded). The D-216 local runs proved a click performed on a
     * stale client-cache node can fail silently (the checkbox toggled nothing
     * and the screen never changed), so the caller must be able to retry; a
     * click that did register surfaces the effect immediately, so the retry
     * loop is a no-op in the honest path. The short effect wait keeps a ghost
     * from burning the stage deadline.
     */
    fun clickUntil(
        clickText: String,
        effectText: String,
        attempts: Int = 5,
    ) {
        repeat(attempts) {
            click(clickText)
            try {
                await(10000) { has(effectText) }
                return
            } catch (ignored: IllegalStateException) {
            }
        }
        error("click effect not observed: $clickText -> $effectText")
    }

    /**
     * D-208: when the cached walk finds no visible scrollable container, one
     * rate-limited forced reset plus a single re-walk run before the error, so
     * a client cache frozen on a previous screen (run 37130347905: saf_import
     * failed in 825ms with `scroll container absent` while the frame-buffer
     * screenshot showed the import screen fully rendered) cannot fail the
     * stage while the real tree is fine. Containment is scoped precisely: the
     * reset itself (the setServiceInfo replacement) is fully contained and
     * never throws, while the re-walk carries the same exposure class as the
     * pre-existing first walk -- no new failure class. The reset is limited
     * by the shared stamp and never ticks (its callers own the deadline
     * checks), and the error text is unchanged when the re-walk still finds
     * nothing.
     */
    fun scrollable(): AccessibilityNodeInfo {
        widestVisibleScrollable()?.let { return it }
        if (missResetDue(SystemClock.elapsedRealtime(), lastResetElapsedMs)) {
            lastResetElapsedMs = SystemClock.elapsedRealtime()
            try {
                resetAutomationCache()
            } catch (ignored: Throwable) {
                // Contained by contract: scrollable has no writer access, so
                // the failed reset is swallowed and the re-walk still answers.
            }
        }
        return widestVisibleScrollable() ?: error("scroll container absent")
    }

    private fun widestVisibleScrollable(): AccessibilityNodeInfo? {
        val rootNode = root() ?: return null
        val rootBounds = bounds(rootNode)
        val rootHasBounds = rootBounds.width() > 0 && rootBounds.height() > 0
        val visible =
            nodes(rootNode)
                .filter { it.isScrollable && it.isVisibleToUser }
                .filter { node ->
                    if (!rootHasBounds) {
                        true
                    } else {
                        val nodeBounds = bounds(node)
                        val visibleWidth = minOf(nodeBounds.right, rootBounds.right) - maxOf(nodeBounds.left, rootBounds.left)
                        val visibleHeight = minOf(nodeBounds.bottom, rootBounds.bottom) - maxOf(nodeBounds.top, rootBounds.top)
                        visibleWidth > 0 && visibleHeight > 0
                    }
                }.filter { node ->
                    !node.isEditable && bounds(node).height() > 100
                }
        val vertical =
            visible.filter { node ->
                node.actionList.any {
                    it == AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN ||
                        it == AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP
                }
            }
        return (if (vertical.isNotEmpty()) vertical else visible).maxWithOrNull(
            compareBy<AccessibilityNodeInfo> { node ->
                if (!rootHasBounds) {
                    bounds(node).width()
                } else {
                    val b = bounds(node)
                    minOf(b.right, rootBounds.right) - maxOf(b.left, rootBounds.left)
                }
            }.thenBy { bounds(it).height() },
        )
    }

    private fun bounds(node: AccessibilityNodeInfo): Rect = Rect().also(node::getBoundsInScreen)

    fun scroll(
        forward: Boolean = true,
        fraction: Float = 0.6f,
    ) {
        tick()
        val container = scrollable()
        val bounds = bounds(container)
        check(bounds.width() > 0 && bounds.height() > 100)
        val distance = bounds.height() * fraction
        val center = bounds.centerY().toFloat()
        val start = center + (if (forward) distance / 2 else -distance / 2)
        val finish = center - (if (forward) distance / 2 else -distance / 2)
        val down = SystemClock.uptimeMillis()
        // D-344 (run 43925110453, 2026-11-17): gesture injection can be REFUSED outright once the
        // app has been force-stopped and relaunched — reopen() does exactly that, and the
        // traversal that follows it died in 10.3s on this check while every semantic click kept
        // working. The same family of refusal already took the month stepper out (D-340) and the
        // flow row's coordinate fallback (D-341), so the fix belongs in this shared primitive:
        // try the gesture, and on refusal drive the SCROLLABLE NODE's own accessibility action,
        // which needs no injection at all. A partial gesture is released either way so a refused
        // injection cannot leave a press held down.
        var pressed = false
        var settledByGesture = false
        try {
            for (step in 0..12) {
                val action = if (step == 0) MotionEvent.ACTION_DOWN else MotionEvent.ACTION_MOVE
                val time = down + step * 15
                val event = MotionEvent.obtain(down, time, action, bounds.centerX().toFloat(), start + (finish - start) * step / 12, 0)
                event.source = InputDevice.SOURCE_TOUCHSCREEN
                val injected = automation.injectInputEvent(event, true)
                event.recycle()
                if (!injected) break
                pressed = true
                if (step == 12) {
                    // Stop moving before release; do not turn traversal into a fling.
                    SystemClock.sleep(160)
                    val up = MotionEvent.obtain(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, bounds.centerX().toFloat(), finish, 0)
                    up.source = InputDevice.SOURCE_TOUCHSCREEN
                    val released = automation.injectInputEvent(up, true)
                    up.recycle()
                    if (!released) break
                    settledByGesture = true
                }
                if (step < 12) SystemClock.sleep(15)
            }
        } finally {
            if (!settledByGesture && pressed) {
                // Best-effort release of a half-injected gesture.
                val up = MotionEvent.obtain(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, bounds.centerX().toFloat(), finish, 0)
                up.source = InputDevice.SOURCE_TOUCHSCREEN
                runCatching { automation.injectInputEvent(up, true) }
                up.recycle()
            }
        }
        if (!settledByGesture) {
            val action = if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            check(container.performAction(action)) { "scroll refused by both gesture injection and the accessibility scroll action" }
            scrollActionFallbacks++
        }
        settledByGesture = false
        settle()
    }

    fun settle() {
        var previous: String? = null
        var stable = 0
        await {
            val current = nodes(root()).filter { it.isVisibleToUser }.joinToString("|") { "${it.text}:${bounds(it)}" }
            stable = if (current == previous) stable + 1 else 0
            previous = current
            stable >= 2
        }
    }

    fun seek(
        text: String,
        forward: Boolean = true,
        maxScrolls: Int = 80,
    ) {
        repeat(maxScrolls) { step ->
            if (has(text, prefix = true)) return
            scroll(forward)
            // D-326 probe (run 43561950134): the walk scrolled ~7 minutes with every probe
            // missing and left no per-window record. Emit the loop's own prefix-probe verdict
            // (a miss — the hit path already returned); no third has() probe, no loop-shape
            // change. The text is the rig's own target literal, not user data.
            if ((step + 1) % 10 == 0) Log.i("ULScaleWalk", "seekFwd step=${step + 1} hit=false text=$text")
        }
        // D-326 probe: the exhaustion record the failure forensics cannot carry (its texts
        // truncate); the literal is the rig's own target, not user data.
        Log.i("ULScaleWalk", "seek exhausted forward=$forward maxScrolls=$maxScrolls text=$text")
        error("UI target not reached")
    }

    fun edge(last: Boolean) {
        val container = scrollable()
        val index = if (last) (container.collectionInfo?.rowCount ?: error("collection size missing")) - 1 else 0
        if (container.actionList.any { it.id == AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_TO_POSITION.id }) {
            check(container.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_TO_POSITION.id, Bundle().apply { putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_ROW_INT, index) }))
            settle()
            return
        }
        var previous = ""
        // D-217 round 14 (evidence23/24): the client tree lags the gestures
        // by ~5 samples, so the FIRST unchanged comparison is not evidence of
        // an edge — it is a lag plateau (observed: the proof failed at the
        // TOP of the disposition card, viewport unmoved). Require eight
        // consecutive unchanged samples — each carrying a forced cache reset
        // and a marker proof — before declaring the edge unproven; a movement
        // resumption resets the count.
        var stationaryCount = 0
        repeat(30000) {
            val current = nodes(root()).filter { it.isVisibleToUser }.joinToString("|") { it.text?.toString().orEmpty() }
            if (current == previous) {
                stationaryCount++
                runCatching { resetAutomationCache() }
                var proven = false
                var proofs = 0
                while (!proven && proofs++ < 3) {
                    proven = has("进入批量确认", prefix = true) ||
                        has("确认整组标记") ||
                        has("最近批量结果", prefix = true) ||
                        has("刷新清单")
                    // D-217 round 21 (closure review): sample over time, not
                    // back-to-back — consecutive has() reads against the
                    // lagging client tree need spacing to observe movement
                    // or resolution.
                    if (!proven) SystemClock.sleep(150)
                }
                if (proven) return
                check(stationaryCount < 8) { "stationary viewport is not a proven edge" }
            } else {
                stationaryCount = 0
            }
            previous = current
            // D-217 round 14 (evidence23): 0.8 gestures freeze this list —
            // the first comparison then reads stationary at the TOP of the
            // card, where none of the edge markers is visible, and the proof
            // fails ("stationary viewport is not a proven edge"). 0.25 is the
            // only fraction that has ever moved this list on device
            // (rounds 8/9/11).
            scroll(last, 0.25f)
        }
        error("edge traversal bound exceeded")
    }

    fun selectSafFixture(fileName: String) {
        // The documentsui window can appear with a readable window list but an
        // unreadable root (node fetches stay empty for the whole default await
        // — observed intermittently on the local channel while the window was
        // focused and the app alive). Close the sheet and re-enter the picker;
        // a fresh window is readable again.
        repeat(3) { attempt ->
            try {
                selectSafFixtureOnce(fileName)
                return
            } catch (failure: IllegalStateException) {
                if (attempt == 2) throw failure
                runCatching { automation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK) }
                await(20000) { has("导入支付宝账单") }
            }
        }
    }

    private fun selectSafFixtureOnce(fileName: String) {
        // The caller opens the import screen via [openImportViaDrawer] (the
        // drawer's menu button, then the 导入账单 row) and returns; on a fast
        // host the import screen can still be unrendered when the first seek
        // fires, and seeking on the (unscrollable, empty) home tree dies with
        // "scroll container absent" — the local-small run's saf_import failure
        // at 810ms. Await the format entry itself: await polls has() with the
        // D-208 rate-limited resets, so a stale cache cannot hide the screen.
        await { has("支付宝账单（CSV）") }
        seek("支付宝账单（CSV）", forward = false)
        val format = findNode { it.text?.toString() == "支付宝账单（CSV）" } ?: error("Alipay format entry absent")
        // D-376 batch 3B: step 0 selects one of the five bill channels; the single full-width action
        // then names the selected channel. Select Alipay first, then tap ITS action label.
        clickNode(format)
        // The full-width action follows the channel list; seek it forward when it starts below the fold.
        seek("导入支付宝账单", forward = true)
        val action = findNode { it.text?.toString() == "导入支付宝账单" && it.isVisibleToUser } ?: error("Alipay channel action absent")
        clickNode(action)
        await {
            automation.windows.mapNotNull { it.root }.any { it.packageName?.toString()?.contains("documentsui") == true }
        }
        var navigated = false
        await {
            val picker = automation.windows.mapNotNull { it.root }.firstOrNull { it.packageName?.toString()?.contains("documentsui") == true } ?: return@await false
            val entries = nodes(picker)
            val file = entries.firstOrNull { it.text?.toString() == fileName && it.isVisibleToUser }
            if (file != null) {
                clickNode(file)
                true
            } else {
                val downloads = entries.firstOrNull { it.text?.toString() in listOf("下载", "Downloads") && it.isVisibleToUser }
                if (downloads != null && !navigated) {
                    clickNode(downloads)
                    navigated = true
                }
                if (downloads == null && !navigated) {
                    entries.firstOrNull { it.contentDescription?.toString() in listOf("显示根目录", "Show roots", "打开导航抽屉", "Open navigation drawer") }?.let(::clickNode)
                }
                false
            }
        }
    }

    private fun candidateNodes(): List<AccessibilityNodeInfo> {
        val container = scrollable()
        val viewport = bounds(container)
        val labeled =
            nodes(container).filter { node ->
                node.isVisibleToUser &&
                    node.actionList.any { it.label?.toString() == "查看候选详情" } &&
                    bounds(node).let { it.height() > 0 && it.top >= viewport.top && it.bottom <= viewport.bottom }
            }
        if (labeled.isNotEmpty()) return labeled.sortedBy { bounds(it).top }
        // D-216 fallback: the labeled click action may never surface to the
        // instrumentation client, and the container-scoped walk can miss the
        // rendered rows entirely (both observed in the local-small runs where
        // this path had never executed anywhere before). Locate row roots by
        // content from the window root instead — a superset walk that does not
        // depend on which scrollable the client exposes — after one
        // rate-limited forced cache reset clears any stale client tree.
        // Ascend from a visible amount text to the nearest ancestor carrying
        // the candidate metadata line, then to the nearest clickable node —
        // the same row the labeled action would have identified. Signature
        // exactness is unchanged.
        if (missResetDue(SystemClock.elapsedRealtime(), lastResetElapsedMs)) {
            lastResetElapsedMs = SystemClock.elapsedRealtime()
            try {
                resetAutomationCache()
            } catch (ignored: Throwable) {
                // Contained by contract, same as findNode/scrollable.
            }
        }
        val amount = Regex("^[0-9]+\\.[0-9]{2} CNY$")
        // D-369 C / P2-1: the Android kind line carries Chinese business labels and the Shanghai
        // wall clock without a `T` (`yyyy-MM-dd HH:mm`; the oracle's `ScaleRow.metaText` restates
        // the same shape).
        val meta = Regex("类型 普通收支；发生 [^；]+；方向 支出；状态 交易成功；重复 ")
        val roots = ArrayList<AccessibilityNodeInfo>()
        for (text in nodes(root())) {
            if (!text.isVisibleToUser || !amount.matches(text.text?.toString() ?: "")) continue
            if (bounds(text).height() <= 0) continue
            var node = text.parent
            var hops = 0
            while (node != null && hops++ < 8) {
                if (meta.containsMatchIn(labels(node).joinToString("\n"))) {
                    var click: AccessibilityNodeInfo? = node
                    var clickHops = 0
                    while (click != null && clickHops++ < 4 && !click.isClickable) click = click.parent
                    click?.let { roots += it }
                    break
                }
                node = node.parent
            }
        }
        return roots.distinctBy { bounds(it) }.sortedBy { bounds(it).top }
    }

    private fun signature(node: AccessibilityNodeInfo): String = signatureOrNull(node) ?: error("candidate signature absent")

    /**
     * D-217 review: the nullable signature used by the collect-only traversal.
     * A node that carries an amount but no candidate metadata (the labeled-action
     * path can surface such a row) is skipped instead of aborting the whole pass;
     * the then-missing row fails the strict multiset comparison in reopen(), so
     * the coverage mandate still lands at the acceptance boundary. Detail
     * navigation keeps the strict [signature], where a malformed target must
     * fail loudly.
     */
    private fun signatureOrNull(node: AccessibilityNodeInfo): String? {
        val text = labels(node).joinToString("\n")
        val amount = Regex("[0-9]+\\.[0-9]{2} CNY").find(text)?.value ?: return null
        val meta = Regex("类型 普通收支；发生 [^\n]+?；方向 支出；状态 交易成功；重复 (?:无|[^\n]+)").find(text)?.value ?: return null
        return "$amount|$meta"
    }

    fun openCandidate(
        row: ScaleRow,
        expected: List<ScaleRow>,
    ) {
        val rank = expected.indexOfFirst { it.id == row.id }
        check(rank >= 0)
        // Detail navigation, not traversal coverage: a unique live signature
        // stays mandatory. The indexed scrollToPosition jump is an accelerator
        // for deep ranks, not a precondition — the local-small run proved the
        // review LazyColumn can render without exposing ACTION_SCROLL_TO_
        // POSITION to the instrumentation client (180s await never saw it;
        // detail_decision had never executed anywhere before), while the
        // signature loop below is the actual navigation mechanism and keeps
        // its own bound. Jump when the action exists; always fall through to
        // the bounded loop.
        val container = widestVisibleScrollable()
        if (container != null && container.actionList.any { it.id == AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_TO_POSITION.id }) {
            check(
                container.performAction(
                    AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_TO_POSITION.id,
                    Bundle().apply {
                        putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_ROW_INT, rank + 200)
                    },
                ),
            )
            settle()
        }
        // Deterministic scan (D-216): the list renders the product's own class
        // groups in query order, which is a different domain from the
        // displayRows (group, id) rank the loop used to compare against — the
        // local-small runs showed the rank heuristic oscillating forever
        // without ever visiting the target. Scroll to the top (backward until
        // the row window is stationary), then scan forward exactly once until
        // the unique signature appears or the list bottom proves stationary.
        // The client tree flaps (D-203 family): one whole pass can miss the
        // target row, so the pass runs twice with a forced cache reset between
        // attempts before the honest failure.
        for (attempt in 0 until 2) {
            if (attempt > 0) runCatching { resetAutomationCache() }
            var previous = ""
            var topScrolls = 0
            while (topScrolls++ < 30) {
                val current = candidateNodes().joinToString("|") { signature(it) }
                // An empty window means no rows are visible at all: nothing is
                // above to reach, and waiting for rows here burned the whole
                // stage budget once already.
                if (current.isEmpty() || current == previous) break
                previous = current
                scroll(forward = false, fraction = 0.8f)
            }
            var scans = 0
            while (scans++ < 60) {
                // The client tree flaps: the same position can read empty (or
                // miss the target) on one walk and read fine on the next.
                // Re-walk each position a bounded three times before scrolling
                // on.
                var rows = candidateNodes()
                var matched = rows.firstOrNull { signature(it) == row.signature }
                var polls = 0
                while (matched == null && polls++ < 2) {
                    rows = candidateNodes()
                    matched = rows.firstOrNull { signature(it) == row.signature }
                }
                matched?.let {
                    clickNode(it)
                    // A ghost match (stale-cache node that does not open the
                    // detail) must not burn the stage deadline in the 180s
                    // default await; retry the scan instead.
                    val opened =
                        try {
                            await(20000) { has("候选详情") }
                            true
                        } catch (ignored: IllegalStateException) {
                            false
                        }
                    if (opened) return
                }
                val top = rows.firstOrNull()?.let { bounds(it).toString() + signature(it) } ?: ""
                scroll(forward = true, fraction = 0.8f)
                val after = candidateNodes().firstOrNull()?.let { bounds(it).toString() + signature(it) } ?: ""
                if (top.isNotEmpty() && top == after) break
            }
        }
        error("unique candidate not reached (rank=$rank, deterministic scan exhausted)")
    }

    /**
     * D-217: detail navigation without an oracle read, by exact rendered amount.
     * D-320 narrows the target without changing the mechanism: the caller passes
     * the amount of a candidate on the review list's FIRST loaded page (the
     * session imported first during preparation), never a deep row's amount. On
     * the gated `maximum` profile that page holds only the first session's rows,
     * whose per-ordinal amounts are distinct, so the amount is unique among the
     * page's rows and any visible row carrying it IS the target row; on the
     * smaller diagnostic profiles the page can mix sessions, so
     * [openFirstPageCandidate] scopes the same assertion to the confirmable
     * class. The visible-row criterion itself is unchanged: more than one
     * matching row is a real anomaly, never a scoping problem to retry around.
     *
     * D-217 round 7 (device ground truth: evidence13 local-small, evidence8
     * tree-lag samples): after the top seek the walk performs the pre-D-217
     * ACTION_SCROLL_TO_POSITION accelerator when the container exposes it
     * (CI-hosted runners do; the local emulator does not — D-216), jumping to
     * [jumpIndex] + 12. [jumpIndex] is the target's candidate index WITHIN the
     * first page (a bounded constant, `0 until` the page's candidate count). The
     * +12 slack stays undershoot-biased: it lands in the non-candidate preamble
     * ahead of the rows (title bar, dividers, format section and entries, intake
     * summary lines, pending header, group header), and any shortfall is
     * absorbed by the forward scan below, while an overshoot past the target is
     * unrecoverable because the scan never moves backward. Without the action
     * (the local channel) the bounded scan from the top is the whole mechanism:
     * the page's rows sit a viewport or two down.
     */
    fun openCandidateByAmount(
        amount: Long,
        jumpIndex: Int,
    ) {
        val target = amountText(amount)
        openCandidate(jumpIndex, "amount=$target", { has(target) }) { rows ->
            // D-320 review B1: the amount alone stops being an identity once the
            // target is a shared-session row — every shared session carries the
            // same amounts (`sessionAmountOffset(i) == 0`), so an amount-only
            // match can open a LATER session's row: same amount, but `DEFERRED`
            // folded and therefore no decision form. The folded-status marker is
            // the class discriminator: the target row folds nothing (`重复 无`),
            // the decoy always does.
            val matches =
                rows.filter { row ->
                    signatureAmount(row) == target && hasNoFoldedDuplicateStatus(row)
                }
            // Global uniqueness WITHIN that class is a fixture invariant: more than
            // one visible row carrying the amount and no folded status is a real
            // anomaly, not a scoping problem to retry around.
            if (matches.size > 1) error("target amount is not unique among unfolded rows on screen (count=${matches.size} amount=$target)")
            matches.singleOrNull()?.let { row -> row to target }
        }
    }

    /**
     * D-320: opens the first confirmable candidate of the review list's first
     * page and returns its amount in minor units.
     *
     * Why the page starts with one session: preparation imports the shared
     * sessions first (`session-01` … `session-05`) and the unique-rows session
     * last, so the smallest candidate ids — the page the paged read loads
     * (D-293) — begin with `session-01`'s rows (on `maximum` they fill the whole
     * 50-candidate page, because `rowsPerSession` exceeds the page size).
     * Confirmability is the row's rendered class: the fold counts only the
     * duplicate relations whose subject is the candidate itself (relations are
     * created with the newly imported source as subject), so `session-01` —
     * imported before any duplicate comparison exists — folds no duplicate
     * status at all and stays `PENDING_USER_DECISION`: selectable, with the
     * decision form. Every later shared session — the main SAF session included —
     * folds `DEFERRED` into `SUSPECTED_DUPLICATE_PENDING_REVIEW` (not selectable,
     * no form); the unique-rows session is confirmable but its candidates are not
     * in the first page.
     *
     * Why the amount is read from the rendered row instead of assumed: the list
     * orders by `candidate_id` (UUIDv7, RFC 9562), and ids minted inside one
     * millisecond are ordered by their random bits, so a fixed ordinal — the
     * fixture's `ordinal-0` included — is not structurally guaranteed to be on
     * the page. [amountRange] is the spec-derived amount range of the session
     * imported first (`seed + 1 + sessionAmountOffset(0)`, one amount per
     * ordinal), so the observed amount is checked against the spec instead of a
     * hand-written literal. The visible-row uniqueness criterion is not relaxed:
     * the selected amount must appear exactly once among the visible rows of the
     * confirmable class (on `maximum` that class is the whole page, so the
     * assertion is exactly the page-wide one).
     */
    fun openFirstPageCandidate(
        amountRange: LongRange,
        jumpIndex: Int,
    ): Long {
        val opened =
            openCandidate(jumpIndex, "range=$amountRange", { false }) { rows ->
                val candidates = rows.mapNotNull { row -> signatureAmount(row)?.let { amount -> row to amount } }
                val selected = candidates.firstOrNull { (row, amount) -> amountMinor(amount) in amountRange && isConfirmableCandidate(row) }
                selected?.let { (_, amount) ->
                    val count = candidates.count { (row, other) -> other == amount && isConfirmableCandidate(row) }
                    check(count == 1) { "first-page amount is not unique on screen (count=$count amount=$amount)" }
                }
                selected
            }
        return amountMinor(opened)
    }

    /**
     * D-320: the shared bounded navigation core of [openCandidateByAmount] and
     * [openFirstPageCandidate]. [ready] is the caller's extra liveness predicate
     * (the amount path uses the target's own text; the first-page path relies on
     * the review-surface markers alone); [select] maps the visible candidate rows
     * to the row to click plus the amount text the detail screen must then show.
     * Returns the opened candidate's amount text.
     *
     * Both callers target the list's first loaded page, so the 160-step bound is
     * generous; the bound is deliberately NOT raised (D-320 R4) — the same
     * stationary verdict and forward-only scan keep a missed target an honest
     * failure instead of a silent pass.
     */
    private fun openCandidate(
        jumpIndex: Int,
        label: String,
        ready: () -> Boolean,
        select: (List<AccessibilityNodeInfo>) -> Pair<AccessibilityNodeInfo, String>?,
    ): String {
        var targetDescription = label
        // The review screen can be parked anywhere between its "recent
        // imports" header and the candidate groups; any of these markers (or
        // the caller's own readiness predicate) proves the review surface is
        // live.
        await { hasImportPreviewTitle() || has("刷新清单") || has("待确认——缺用户决策", prefix = true) || ready() }
        var scans = 0
        var sawTargetRow = false
        var clickAttempts = 0
        for (attempt in 0 until 2) {
            if (attempt > 0) runCatching { resetAutomationCache() }
            // Seek the list top first: the TitleBar (「刷新清单」, the first
            // render item of the review list, P503ImportReviewPresentation)
            // is visible only at the top, seekBackToTop returns immediately
            // when it is already visible, and a container that refuses to
            // move ends the seek bounded with no error. The reset above
            // (attempt 2) clears the stale client tree the first attempt's
            // interactions can leave behind, so the seek's has() reads fresh.
            seekBackToTop("刷新清单")
            // D-217 walk diagnostics (revert before PR if not wanted)
            Log.i("ULScaleWalk", "open seekDone attempt=$attempt markerVisible=${has("刷新清单")} rows=${candidateNodes().size}")
            // D-217 round 7 accelerator: jump when the container exposes
            // ACTION_SCROLL_TO_POSITION (same shape as the pre-D-217
            // [openCandidate] accelerator). [jumpIndex] is a candidate index
            // inside the loaded first page; the +12 item slack is
            // undershoot-biased on purpose — it lands in the non-candidate
            // preamble ahead of the first candidate (title bar, dividers,
            // format section and entries, intake summary including the
            // disclosed 200-record-line display cap on maximum, pending header,
            // group header). A larger constant would overshoot past the
            // target's row, and an overshoot can never be recovered because the
            // scan below never moves backward; any shortfall is absorbed by the
            // bounded scan.
            val jumpRow = jumpIndex + 12
            val container = widestVisibleScrollable()
            val jumpExposed = container?.actionList?.any { it.id == AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_TO_POSITION.id } == true
            if (container != null && jumpExposed) {
                check(
                    container.performAction(
                        AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_TO_POSITION.id,
                        Bundle().apply {
                            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_ROW_INT, jumpRow)
                        },
                    ),
                )
                settle()
            }
            // D-217 walk diagnostics (revert before PR if not wanted)
            Log.i("ULScaleWalk", "open jump attempt=$attempt exposed=$jumpExposed index=$jumpRow")
            var steps = 0
            var stationaryCount = 0
            // D-217 round 8 set the cap at 120 for the 0.25 stride (~3
            // rows/step: the jump accelerator's <= ~201-item undershoot on
            // maximum needed ~70 steps; 120 left margin). D-217 round 21
            // (closure review) halves the advance to 0.12 (~1.5 rows/step),
            // so the arithmetic moved: the same <= ~201-item undershoot now
            // needs ~134 steps, plus up to 8 stationary-verdict samples —
            // the 120 cap can no longer cover it, so the cap is 160.
            // D-320 targets only the first loaded page: the rows sit after the
            // preamble (about one viewport of record lines on local-small, three
            // on maximum), so the surviving 160 cap is generous for every
            // profile and stays unchanged.
            while (steps++ < 160) {
                scans++
                // Staleness hardening: the click/back interactions can stale
                // the client tree mid-scan; every 8th step forces one bounded
                // cache reset, rate-limited by step parity alone (no
                // time-based throttle needed).
                if (steps % 8 == 0) runCatching { resetAutomationCache() }
                val rows = candidateNodes()
                val selected = select(rows)
                if (selected != null) sawTargetRow = true
                // D-217 walk diagnostics (revert before PR if not wanted)
                Log.i("ULScaleWalk", "open scan attempt=$attempt step=$steps selected=${selected != null} rows=${rows.size} stationaryCount=$stationaryCount")
                // D-217/D-320: the caller's selector owns the target's
                // uniqueness criterion (both public wrappers assert it); this
                // core only clicks the single row it is handed.
                selected?.let { (row, target) ->
                    targetDescription = "target=$target"
                    clickAttempts++
                    clickNode(row)
                    // A ghost match (stale-cache node that does not open the
                    // detail) must not burn the stage deadline in the 180s
                    // default await; retry the scan instead.
                    val opened =
                        try {
                            await(20000) { has("候选详情") }
                            true
                        } catch (ignored: IllegalStateException) {
                            false
                        }
                    // The coordinate-tap fallback can land on a stale node
                    // whose rendered neighbor is a different row, so the
                    // detail must show the target amount; a wrong row cannot
                    // be selected at all, so back out and keep looking.
                    // D-217 walk diagnostics (revert before PR if not wanted)
                    Log.i("ULScaleWalk", "open click attempt=$attempt step=$steps clicks=$clickAttempts opened=$opened targetVisible=${has(target)}")
                    if (opened && has(target)) return target
                    if (opened) {
                        click("‹ 返回")
                        await { hasImportPreviewTitle() || has("刷新清单") }
                    }
                }
                // Advance and detect the stationary bottom exactly like
                // collectTraversal (first-row bounds+signature identical
                // before/after). The client tree lags the gestures (round-4
                // evidence: the first visible row changes only every ~5 scroll
                // steps), so a SINGLE unchanged sample cannot distinguish the
                // list bottom from a tree that is not refreshed yet — the
                // round-5 attempts (evidence8) both died on it, steps after
                // the candidate rows first appeared. A stationary verdict
                // requires eight consecutive unchanged samples, each followed
                // by a forced refresh and another scroll attempt; eight
                // samples cannot occur in the first steps, so the old
                // minimum-scan guard is subsumed, and eight exceeds the ~5
                // gesture plateau so the verdict cannot fire inside a
                // tree-lag window where the list is actually moving
                // (round-4-era evidence6 logcat: firstRow plateaus of ~5
                // steps between advances).
                val top = rows.firstOrNull()?.let { bounds(it).toString() + signatureOrNull(it) } ?: ""
                // D-217 round 8: the advance scroll used fraction 0.25 — the
                // only fraction that had ever moved this list on device
                // (evidence6, round-4-era walk at 0.25: the first-row amount
                // advanced across all 40 steps), while the 0.6 gestures of
                // rounds 5-7 left rows frozen (evidence14: rows stay 10-11
                // across every step, three consecutive cache-reset samples
                // read an identical first row). The mechanism why 0.6 fails
                // is unknown; the evidence is what fixes the parameter.
                // D-217 round 21 (closure review): halved to 0.12, the
                // round-11 stride already proven in collectTraversal — at
                // ~3 rows/gesture the client tree's ~5-sample lag advances
                // the view ~15 rows between samples, more than the
                // ~10-11-row window, so a sample can skip rows entirely
                // (evidence17's signature loss); at ~1.5 rows/gesture the
                // lag advance is ~7-8 rows, inside the window.
                scroll(forward = true, fraction = 0.12f)
                val after = candidateNodes().firstOrNull()?.let { bounds(it).toString() + signatureOrNull(it) } ?: ""
                if (top.isNotEmpty() && top == after) {
                    stationaryCount++
                    if (stationaryCount >= 8) break
                    // The tree lags the gestures: force a fresh tree before
                    // the next sample so "not refreshed yet" is not counted
                    // as stationary.
                    runCatching { resetAutomationCache() }
                } else {
                    stationaryCount = 0
                }
            }
        }
        error("candidate not reached ($targetDescription sawTargetRow=$sawTargetRow clickAttempts=$clickAttempts scans=$scans)")
    }

    /**
     * D-217: collect-only traversal, multiset-preserving. Walks the review list
     * top-down — one forward pass to the stationary bottom of the loaded list
     * (D-352 loads every page first) — recording ONE entry per rendered row
     * occurrence, and returns the collected signature list (the caller stores it
     * as observedCandidates). The list renders the product's class groups in
     * query order, a different domain from the spec's row order, so no in-chain
     * alignment is attempted; the walk is compared against [expectedWindow], which
     * the caller builds as `snapshot.rows.take(rows)` — the candidate-id prefix
     * the pages load, NOT the whole population's `displayRows` class order
     * (D-351) — as an exact multiset (same size, same frequencies), and since
     * D-352 that comparison runs once, at the end of this function
     * ([verifyTraversalWindow]).
     *
     * Overlap resolution, not value dedupe: a signature is NOT injective (the
     * maximum fixture has ~11,000 distinct signatures for 61,000 rows, so a
     * value-keyed set can never reach the true row count). Because the same
     * signature repeats adjacently in the fixture (a value can appear many
     * rows in a row), the overlap length must be UNIQUE: if more than one k in
     * 1..min(window, collected) satisfies collected.takeLast(k) ==
     * window.take(k), the true boundary is unrecoverable and guessing the
     * largest k can silently drop or double-count rows. So each scroll step
     * requires exactly one matching k and appends only window.drop(k); a
     * window that matches none, or matches more than one k, is a blind/
     * skipped or boundary-ambiguous viewport and is retried with the bounded
     * backward nudge under one shared budget, erroring only when the
     * budget is exhausted. The first non-empty window seeds the collection
     * whole (there is no collected prefix to overlap against yet). This is
     * the pre-D-217 [traverse] overlap mechanism
     * (scaleWindowOffset + its retry loop) without its oracle dependency: it
     * needs no expected order and no oracle read, so it stays inside the D-212
     * wall.
     *
     * D-349 — the walk covers a bounded contiguous PREFIX, because the maximum
     * profile's list is paged: [IMPORT_REVIEW_PAGE_ROWS] rows per page, the next
     * page behind the 「加载更多明细」 footer (`onLoadMore` load-more path). A scroll-only walk
     * therefore parks at the end of page one; run 44111466778 collected exactly 50
     * rows, parked, and failed the old `sawAnchor` gate, whose unique-session row
     * sits at rank 61,000. Measured on that run: 1.01s per scan at 0.78 rows per
     * scan, so an exhaustive walk needs ~21.9h and 1,220 clicks. The walk now
     * takes [targetRows] rows — whole pages — and proves the covered slice as an
     * exact multiset once, at the end (D-352). That proof is what makes the prefix
     * acceptable: the covered range is proven to hold each expected row exactly
     * once, so a dropped or duplicated row fails loudly instead of disappearing
     * into a short list.
     * [loadNextPage] clicks the affordance and waits (bounded) for the list to
     * grow. The click is a read trigger only — one keyset page read through the
     * product's own path, no write — so the traversal stage's state-silence
     * invariant survives, and the stage's tail re-reads the oracle and asserts
     * equality, which is what proves it.
     *
     * D-351 — [expectedWindow] is the CANDIDATE-ID prefix the pages load, not the
     * whole list's class order. The review list pages by keyset on `candidate_id`
     * (`candidate_id > cursor ORDER BY candidate_id LIMIT 50`, adapter cursor
     * bound to "" for the first page, `AppendImportReviewPage` appending), so
     * after k pages the loaded candidates are exactly the first 50k of the
     * oracle's own `ORDER BY c.candidate_id` sequence, rendered class-major
     * within that slice. Comparing against `displayRows.take(50k)` instead — the
     * class-then-id order of the WHOLE population — mixes two different
     * sequences: run 44127054663 failed at 50/50 that way, because the chain
     * confirmed one candidate of the loaded page and the class order therefore
     * pulled one row from beyond the page into its place. The proof compares
     * multisets (the render order inside a slice is class-major, the load order
     * is not) and, on mismatch, records the payload [onSeamMismatch] is handed
     * so the failure can be judged from the artifact instead of another run.
     *
     * D-352 — LOAD-THEN-WALK. The list renders the whole loaded slice class-major
     * (`importCandidateClassGroups` filters `view.rows` by
     * `IMPORT_CANDIDATE_CLASS_DISPLAY_ORDER`, and the adapter appends each keyset
     * page to `view.rows`), so loading page two re-renders the one confirmed row
     * after 99 pending rows instead of 49 while the viewport keeps its pixel
     * offset. Run 44144034199 hit exactly that: page one's seam passed
     * (collected=50, tail = the chain-confirmed ordinal-0 row), the page-two load
     * re-ordered the slice, the viewport no longer overlapped the collected tail,
     * no k satisfied the unique-contiguous-overlap rule, and the fourth backward
     * retry threw "traversal window did not overlap" — structurally, at all
     * eleven page boundaries. So no walk runs between the loads: every page is
     * loaded up front, the viewport returns to the top once, one walk covers the
     * now-static list, and the exact multiset proof runs once at the end. Same
     * acceptance strength — the same [targetRows]-row window and the same exact
     * multiset equality — checked once instead of at each page seam.
     *
     * [targetRows] is the walk's whole bound; the internal safety cap
     * (targetRows*4 + 200) keeps the pre-D-349 stuck-viewport guard shape above
     * the worst-case rows-to-scans ratio.
     */
    fun collectTraversal(
        targetRows: Int,
        expectedWindow: (rows: Int) -> List<String>,
        onSeamMismatch: (JSONObject) -> Unit,
    ): List<String> {
        // D-217: the previous stage may have left the app on the detail
        // screen (its back click can silently fail on a stale node); the
        // detail screen has no scrollable container, so edge() below would
        // die there. Return to the review list with a verified click, then
        // run the top walk.
        if (has("候选详情")) {
            click("‹ 返回")
            await { hasImportPreviewTitle() || has("刷新清单") }
        }
        // D-217 round 4: the previous "do NOT rely on backward scrolling"
        // reasoning removed the top walk and left a downward-only walk
        // from an unknown parking position — exactly the fragility the round-3
        // device run then hit. Seek the list top first — the TitleBar
        // (「刷新清单」, the first render item of the review list) is
        // guaranteed on this screen at this stage and is visible only at the
        // top; seekBackToTop is bounded and never throws when the container
        // refuses to move, so this call itself stays silent — a top it cannot
        // reach is caught by the end-of-walk multiset proof (D-352), and the
        // return-trip assertion below names the same failure at the second trip.
        // D-217 round 5: the old small downward header-search loop with its
        // fatal `check(found)` gate is REMOVED. The header anchor added
        // nothing the collection itself does not already pin, and the same
        // mid-list/stale-tree fragility that broke the detail walk would kill
        // traversal at exactly that gate; the covered-window multiset proof
        // (D-349/D-351, run once at the end since D-352) pins the covered range
        // harder than any header sighting. The pending group is
        // the FIRST group of the review list, so the first non-empty window
        // after the top seek is the pending group's own rows and the seeding
        // logic below starts the collection correctly.
        seekBackToTop("刷新清单")
        // D-217 walk diagnostics (revert before PR if not wanted)
        Log.i("ULScaleWalk", "collect seekDone markerVisible=${has("刷新清单")} pendingVisible=${has("待确认——缺用户决策", prefix = true)} rows=${candidateNodes().size}")
        check(targetRows > 0 && targetRows % IMPORT_REVIEW_PAGE_ROWS == 0) { "traversal prefix target must be whole pages: $targetRows" }
        // D-352 phase 1 — load every page first and read no row between the loads.
        // Page one is already loaded, so a whole-page target needs one click per
        // remaining page; [loadNextPage] logs each load's reveal steps and growth
        // wait, so a stuck affordance is diagnosable from logcat instead of from
        // another run.
        traversalPages = 1
        traversalPageClicks = 0
        repeat(targetRows / IMPORT_REVIEW_PAGE_ROWS - 1) {
            loadNextPage()
            traversalPages++
        }
        // D-352 phase 2 — return to the top ONCE, then walk the now-static list. The
        // loads leave the viewport at the bottom of the loaded slice, so this return
        // trip spans the whole prefix. D-354: it uses the 0.6 stride the reveal proves on
        // this very list (0.25 backward was never exercised outside the list top), and the
        // bound is two return trips' worth at the measured ~3 rows per 0.6 gesture.
        seekBackToTop("刷新清单", maxSteps = targetRows / SEEK_TOP_ROWS_PER_SCROLL * 2, stride = 0.6f)
        // D-352 review: seekBackToTop is silent by contract (it can also stop stationary), so the
        // return trip gets its own assertion. 「刷新清单」 is the list's own first render item
        // (ImportReviewRenderItem.TitleBar), visible only at the top; without this check a short trip
        // surfaces ~20 minutes later as "traversal prefix incomplete" or a multiset mismatch — the
        // wrong diagnosis for a viewport that never got back.
        check(hasImportPreviewTitle() || has("刷新清单")) {
            "traversal top return failed: the preview title 「共 N 笔明细」 was not visible after the return-trip seek " +
                "(pages=$traversalPages maxSteps=${targetRows / SEEK_TOP_ROWS_PER_SCROLL * 2}); the walk would start mid-list"
        }
        Log.i("ULScaleWalk", "collect loaded markerVisible=${has("刷新清单")} pages=$traversalPages rows=$targetRows clicks=$traversalPageClicks")
        val collected = ArrayList<String>()
        // Bound by collected size, not a fixed scan budget: each forward scroll
        // advances ~1.5 rows of an ~11-13-row viewport (round-11 fraction
        // 0.12). safetyCap = targetRows*4 + 200 stays comfortably above that
        // worst-case rows-to-scans ratio while still terminating a
        // stuck/duplicated viewport (the pre-D-217 `traverse` bounded against
        // the oracle size for the same reason).
        val safetyCap = targetRows.toLong() * 4L + 200L
        var scans = 0L
        var retries = 0
        var stationaryCount = 0
        while (collected.size < targetRows && scans++ < safetyCap) {
            val sizeBefore = collected.size
            val window = candidateNodes().mapNotNull(::signatureOrNull)
            if (window.isEmpty() && collected.isEmpty()) {
                // Nothing rendered yet (the header just settled): one plain
                // forward scroll without an overlap claim.
                scroll(fraction = 0.3f)
                continue
            }
            if (collected.isEmpty()) {
                // Seed (round-2 review fix): the first non-empty window has
                // no collected prefix to overlap against, so the WHOLE
                // window becomes the collected prefix and the overlap
                // discipline starts with the next window. Without this the
                // first step computes minOf(window.size, 0) = 0, matches
                // nothing, and burns the retry budget on every start.
                collected.addAll(window)
            } else {
                // Require a UNIQUE contiguous overlap confined to the
                // collected prefix; a repeated signature (the fixture renders
                // shared values adjacently) makes multiple k match, and any
                // guess can drop or double-count rows. Mirrors
                // scaleWindowOffset's uniqueness requirement in the old
                // traverse.
                val maxK = minOf(window.size, collected.size)
                val matches =
                    (1..maxK).filter { k ->
                        collected.subList(collected.size - k, collected.size) == window.subList(0, k)
                    }
                // Ambiguity (multiple matching k) retries under the SAME
                // bounded budget as the no-overlap path instead of erroring
                // immediately: it arises when a viewport boundary lands
                // inside a run of identical signatures, and a different
                // scroll offset moves that boundary and usually resolves it,
                // while the fixture's real render is session-major ascending
                // (adjacent amounts differ), so ambiguity is a
                // low-probability event, not a structural one. One shared
                // counter keeps the total budget honest, and the loud error
                // remains the last resort — a k is never guessed silently.
                if (matches.size != 1) {
                    val reason = if (matches.isEmpty()) "traversal window did not overlap" else "ambiguous traversal window"
                    check(++retries <= 4) { reason }
                    // D-217 round 11: a no-overlap window means rows were
                    // SKIPPED — the missed rows lie ABOVE the window, so the
                    // old back-0.2-then-forward-0.3 nudge moved net forward,
                    // the wrong direction for a gap. A single backward 0.3
                    // scroll restores the overlap with the stale tail; the
                    // normal forward stride then re-covers the gap.
                    scroll(forward = false, fraction = 0.3f)
                    continue
                }
                collected.addAll(window.subList(matches.single(), window.size))
            }
            retries = 0
            val top = candidateNodes().firstOrNull()?.let { bounds(it).toString() + signatureOrNull(it) } ?: ""
            // D-217 round 9: 0.25 was the only fraction that had ever moved
            // this list on device (evidence6, round-4-era walk at 0.25: the
            // first-row amount advanced across all steps), while the 0.8
            // gestures of rounds 5-7 left rows frozen (evidence14: rows stay
            // 10-11 across every step, three consecutive cache-reset samples
            // read an identical first row). The mechanism why 0.8 fails is
            // unknown; the evidence is what fixes the parameter.
            // D-217 round 11: halved to 0.12 (~1.5 rows/gesture). Evidence17
            // (round 10) collected 117 of 125: the a11y tree lags the
            // gestures by ~5 samples, so at ~3 rows/gesture the tree can
            // advance ~15 rows between samples — more than the ~10-11-row
            // window — and a sample then skips rows entirely, a loss the
            // unique-overlap merge can never recover. At ~1.5 rows/gesture
            // the ~5-gesture lag advance is ~7-8 rows, under the window, so
            // no window can skip rows.
            scroll(forward = true, fraction = 0.12f)
            val after = candidateNodes().firstOrNull()?.let { bounds(it).toString() + signatureOrNull(it) } ?: ""
            // Bottom verdict — D-217 round 10: movement is decided by
            // COLLECTION GROWTH, not the first-row comparison alone. The
            // first-row bounds+signature comparison is unreliable because
            // the client tree lags the gestures: the tree's first row can
            // read identical for many consecutive samples while the list is
            // actually moving (evidence16, round-9 run: stationaryCount
            // climbed 1->7 across scans 8-14 while collected grew 12->28
            // over the same scans — the merge kept appending new rows, so
            // the list provably moved, yet the 8-sample first-row verdict
            // was about to fire). The unique-overlap merge appends exactly
            // when new rows appear, so collected growth is the
            // authoritative movement signal: a sample counts toward the
            // stationary verdict ONLY when the first row is unchanged AND
            // the collection did not grow during the step, and any growth
            // resets the counter no matter what the first-row comparison
            // says. With growth absorbing the tree-lag plateaus, 5
            // consecutive no-growth samples — each unchanged sample still
            // followed by a forced refresh and another scroll attempt —
            // mean the viewport is truly parked at the bottom.
            val growth = collected.size - sizeBefore
            val firstRowUnchanged = top.isNotEmpty() && top == after
            // D-217 walk diagnostics (revert before PR if not wanted);
            // round 11 adds first/last window signatures (truncated) so a
            // post-mortem can see window jumps directly.
            val firstSig = window.firstOrNull()?.take(24) ?: "none"
            val lastSig = window.lastOrNull()?.take(24) ?: "none"
            Log.i(
                "ULScaleWalk",
                "collect scan scans=$scans rows=${window.size} collected=${collected.size} growth=$growth " +
                    "stationaryCount=$stationaryCount first=$firstSig last=$lastSig",
            )
            if (firstRowUnchanged) {
                // The tree lags the gestures: force a fresh tree before the
                // next sample so later reads are not stale.
                runCatching { resetAutomationCache() }
            }
            if (firstRowUnchanged && growth == 0) {
                stationaryCount++
                if (stationaryCount >= 5) break
            } else {
                stationaryCount = 0
            }
        }
        // D-352: the old post-loop seam branch tested
        // `traversalPages * IMPORT_REVIEW_PAGE_ROWS < targetRows`, which the load-first
        // shape makes permanently false — every page is loaded before the walk, so
        // [traversalPages] already equals `targetRows / IMPORT_REVIEW_PAGE_ROWS`. The
        // branch is gone and the proof below runs unconditionally; the completeness
        // check keeps its place in front of it, so a short walk still reports
        // "prefix incomplete" with its counts instead of a count-only multiset mismatch.
        check(collected.size == targetRows) {
            "traversal prefix incomplete (collected=${collected.size} target=$targetRows pages=$traversalPages " +
                "clicks=$traversalPageClicks scans=$scans stationary=$stationaryCount)"
        }
        verifyTraversalWindow(collected, expectedWindow, targetRows, onSeamMismatch)
        return collected
    }

    /**
     * D-349/D-351/D-352: the covered window's exact-multiset proof — one call, at the end of the
     * walk (D-352), over the whole prefix the pages loaded. The collected window must equal what the
     * pages have loaded after [rows] candidates — see [collectTraversal] for why that is the
     * candidate-id prefix and not the whole list's class order — as an exact multiset. Four checks,
     * reported separately so a failure names the one that broke instead of only saying "mismatch":
     *
     * 1. count — the walk collected [rows] rows and the expectation holds [rows] rows;
     * 2. no excess — every collected signature is still available in the expected window's
     *    multiplicity, so the walk did not duplicate a row;
     * 3. nothing missing — every expected row of the covered window was collected;
     * 4. every collected row is inside the window — which is a sub-multiset of the whole oracle
     *    population, so nothing outside the covered range was collected.
     *
     * Check 1 cannot fail at the current call site — [collectTraversal] enforces
     * `collected.size == targetRows` before this call, and the caller's snapshot size guard makes
     * `expected.size == rows` — so a `traversalSeamMismatch` payload's `failing` is only ever
     * `missing` and/or `unexpected`; `count`/`countOk` stay as payload shape, not as a live outcome.
     *
     * On failure the host gets [onSeamMismatch] with both sorted lists, both multiset differences
     * with positions, and the collected order in walk order; the logcat line and the thrown message
     * carry the counts and the first difference of each direction. The walk owns no writer, so the
     * payload travels through the caller's evidence object.
     */
    private fun verifyTraversalWindow(
        collected: List<String>,
        expectedWindow: (rows: Int) -> List<String>,
        rows: Int,
        onSeamMismatch: (JSONObject) -> Unit,
    ) {
        val expected = expectedWindow(rows)
        val countOk = collected.size == rows && expected.size == rows
        val expectedSorted = expected.sorted()
        val collectedSorted = collected.sorted()
        val missing = multisetDifference(expectedSorted, collectedSorted)
        val unexpected = multisetDifference(collectedSorted, expectedSorted)
        if (countOk && missing.isEmpty() && unexpected.isEmpty()) return
        val failing =
            listOfNotNull(
                "count".takeIf { !countOk },
                "missing".takeIf { missing.isNotEmpty() },
                "unexpected".takeIf { unexpected.isNotEmpty() },
            ).joinToString(",")
        val firstMissing = missing.firstOrNull()?.take(SEAM_DIAGNOSTIC_CHARS) ?: "none"
        val firstUnexpected = unexpected.firstOrNull()?.take(SEAM_DIAGNOSTIC_CHARS) ?: "none"
        // A walk-order echo is what shows the class-major render order inside the slice; the sorted
        // lists below cannot show it.
        val missingEntries = JSONArray(missing.take(SEAM_DIAGNOSTIC_LIMIT).map { seamEntry(it, expectedSorted, collectedSorted) })
        val unexpectedEntries = JSONArray(unexpected.take(SEAM_DIAGNOSTIC_LIMIT).map { seamEntry(it, collectedSorted, expectedSorted) })
        val payload =
            JSONObject()
                .put("rows", rows)
                .put("failing", failing)
                .put("countOk", countOk)
                .put("collectedCount", collected.size)
                .put("expectedCount", expected.size)
                .put("missingCount", missing.size)
                .put("unexpectedCount", unexpected.size)
                .put("expectedSorted", JSONArray(expectedSorted))
                .put("collectedSorted", JSONArray(collectedSorted))
                .put("collectedWalkOrder", JSONArray(collected))
                .put("missingFromCollected", missingEntries)
                .put("unexpectedInCollected", unexpectedEntries)
                .put("samplesEchoedPerDirection", SEAM_DIAGNOSTIC_LIMIT)
        Log.i(
            "ULScaleWalk",
            "collect seam mismatch rows=$rows failing=$failing collected=${collected.size} expected=${expected.size} " +
                "missing=${missing.size} unexpected=${unexpected.size} firstMissing=$firstMissing firstUnexpected=$firstUnexpected",
        )
        onSeamMismatch(payload)
        error(
            "traversal window mismatch at $rows rows: failing=$failing collected=${collected.size} expected=${expected.size} " +
                "missing=${missing.size} unexpected=${unexpected.size} firstMissing=$firstMissing firstUnexpected=$firstUnexpected",
        )
    }

    /**
     * D-351: the entries of [a] that [b] cannot account for, in [a]'s order — a multiset subtraction,
     * because a signature is not injective (the fixture renders ~11,000 distinct signatures for
     * 61,000 rows).
     */
    private fun multisetDifference(
        a: List<String>,
        b: List<String>,
    ): List<String> {
        val remaining = HashMap<String, Int>()
        b.forEach { remaining[it] = (remaining[it] ?: 0) + 1 }
        return a.filter { signature ->
            val count = remaining[signature] ?: 0
            if (count == 0) {
                true
            } else {
                remaining[signature] = count - 1
                false
            }
        }
    }

    /**
     * D-351: one difference entry with the positions the host needs — the row's index in the list it
     * came from, whether (and where) the other list holds that same signature, and where the other
     * list would have to insert it. An index of -1 means "absent from that list", which separates
     * "the row is missing entirely" from "the row is there but the multiplicity differs".
     */
    private fun seamEntry(
        signature: String,
        own: List<String>,
        other: List<String>,
    ): JSONObject =
        JSONObject()
            .put("signature", signature)
            .put("indexInOwn", own.indexOfFirst { it == signature })
            .put("indexInOther", other.indexOfFirst { it == signature })
            .put("insertionPointInOther", other.count { it < signature })

    /**
     * D-349: loads the review list's next page — one click on the
     * 「加载更多明细」 affordance plus a bounded wait for the list to grow —
     * and returns with the viewport parked at the bottom of the list. The
     * click runs the product's own load-more path (`queryPage(cursor)` appends the page to
     * the rows already rendered), so it is ONE keyset read that writes nothing:
     * the traversal stage's state-silence invariant holds, and the stage's tail
     * re-reads the oracle and asserts equality, which proves it.
     *
     * D-352: [collectTraversal] calls this once per page BEFORE any walk, so every
     * call logs the reveal's step count, both item counts and the growth wait — a
     * stuck affordance is then diagnosable from logcat instead of from another run.
     *
     * Bounded three ways: [click] waits for the affordance itself (and errors
     * when it never appears), the growth wait is [PAGE_LOAD_TIMEOUT_MS], and the
     * click is retried at most [PAGE_LOAD_ATTEMPTS] times before the walk fails.
     * Growth is read from the list's own item count; when the client tree does
     * not expose it, the wait degrades to a single settled read and the next
     * load's own reveal becomes the bound.
     */
    private fun loadNextPage() {
        val revealSteps = revealLoadMoreAffordance()
        val before = renderedItemCount()
        repeat(PAGE_LOAD_ATTEMPTS) { attempt ->
            val clickStarted = SystemClock.elapsedRealtime()
            click(LOAD_MORE_AFFORDANCE)
            traversalPageClicks++
            val grew = awaitPageGrowth(before)
            val after = renderedItemCount()
            Log.i(
                "ULScaleWalk",
                "collect page load pages=${traversalPages + 1} click=$traversalPageClicks attempt=${attempt + 1} " +
                    "revealSteps=$revealSteps itemCount=$before..$after grew=$grew waitedMs=${SystemClock.elapsedRealtime() - clickStarted}",
            )
            if (grew) return
        }
        error("$LOAD_MORE_AFFORDANCE did not extend the review list (itemCount=$before revealSteps=$revealSteps clicks=$traversalPageClicks)")
    }

    /**
     * D-349: brings the affordance into the viewport. It sits directly after the last loaded row, so
     * a viewport parked at that row leaves it just below the fold; D-352's load-then-walk starts the
     * reveal at the top of the loaded slice instead, so the bound is page-sized (see
     * [PAGE_REVEAL_SCROLLS] for why the 0.6 stride is safe here and the 0.12 collection stride is not
     * needed). Returns the steps it spent for [loadNextPage]'s log line.
     */
    private fun revealLoadMoreAffordance(): Int {
        var steps = 0
        while (!has(LOAD_MORE_AFFORDANCE) && steps++ < PAGE_REVEAL_SCROLLS) {
            scroll(forward = true, fraction = 0.6f)
        }
        check(has(LOAD_MORE_AFFORDANCE)) { "「$LOAD_MORE_AFFORDANCE」 not reachable after $steps scrolls" }
        return steps
    }

    /** The review list's own item count, or null when the client tree does not expose it. */
    private fun renderedItemCount(): Int? = runCatching { scrollable().collectionInfo?.rowCount }.getOrNull()

    /** D-349: true once the list's item count grew past [before]; see [loadNextPage] for the bound. */
    private fun awaitPageGrowth(before: Int?): Boolean =
        try {
            await(PAGE_LOAD_TIMEOUT_MS) {
                val now = renderedItemCount()
                if (before == null) now != null else now != null && now > before
            }
            true
        } catch (ignored: IllegalStateException) {
            false
        }

    private fun amountText(amount: Long): String = (amount / 100).toString() + "." + (amount % 100).toString().padStart(2, '0') + " CNY"

    private fun signatureAmount(node: AccessibilityNodeInfo): String? = Regex("[0-9]+\\.[0-9]{2} CNY").find(labels(node).joinToString("\n"))?.value

    /**
     * D-320: exact minor units of a rendered "<whole>.<2dp> CNY" amount. The
     * fixture's candidate amounts are positive outflows, so no sign handling is
     * needed; the decimal split keeps the conversion in integer arithmetic.
     */
    private fun amountMinor(renderedAmount: String): Long {
        val digits = renderedAmount.removeSuffix(" CNY")
        return digits.substringBefore('.').toLong() * 100L + digits.substringAfter('.').toLong()
    }

    /**
     * D-320: whether a candidate row folds NO duplicate status (`重复 无` is the
     * null folded status, `importCandidateMetaText`,
     * P503ImportReviewPresentation.kt:162-169). Shared sessions all carry the same
     * amounts, so this marker — not the amount — is what tells the target row
     * apart from a later session's `DEFERRED` decoy on a mixed first page.
     *
     * Precondition: the row's candidate status is `pending_confirmation`. An
     * `incomplete` or already `confirmed`/`rejected` row also renders `重复 无`
     * but is not selectable and has no decision form
     * (P503ImportReviewPresentation.kt:73-76, P503ImportReview.kt:905-914); the
     * fixture keeps every row pending, so the marker is sufficient here.
     */
    private fun hasNoFoldedDuplicateStatus(node: AccessibilityNodeInfo): Boolean = labels(node).any { it.endsWith("；重复 无") }

    /**
     * D-320: a candidate row's rendered confirmability marker — the selectable
     * class with the decision form. Same rendered fact as
     * [hasNoFoldedDuplicateStatus] under this fixture's precondition, kept as its
     * own name so the first-page selector reads as "is this row confirmable".
     */
    private fun isConfirmableCandidate(node: AccessibilityNodeInfo): Boolean = hasNoFoldedDuplicateStatus(node)

    /**
     * D-217: scrolls backward in small steps until the top of the list is
     * stationary or the given marker text becomes visible; the small fraction
     * keeps each step inside the client tree's refresh window (a full-viewport
     * fling outruns it — the D-203 family blindness).
     *
     * D-217 round 15 (evidence27): the client tree lags the gestures by ~5
     * samples, so a single unchanged before/after comparison is not evidence
     * of the top — it is a lag plateau (observed: this walk exited after one
     * step with stationary=true while the list was still mid-scroll, and the
     * caller's marker await timed out 180s later). Ported the edge() round-14
     * verdict: require eight consecutive unchanged samples — each carrying a
     * forced cache reset and a bounded marker proof — before declaring the
     * walk stationary; a movement resumption resets the count.
     *
     * D-352: [maxSteps] exists for a viewport that starts deep inside a long
     * loaded list. The default 40 steps is the D-217 shape (~3 rows per 0.25
     * gesture ⇒ ~120 rows); [collectTraversal] passes a prefix-sized bound after
     * its loads leave the viewport at the bottom of 600 rows.
     *
     * D-354 (PR #399 `Android instrumented shard 2`, failed twice): [stride] is the backward
     * gesture's fraction, and [scrollByAccessibilityAction] is the fallback that runs when the polled
     * sample shows the gesture changed nothing. The review list proves FORWARD 0.6 gestures — its
     * reveal crossed a whole page in 12 and 17 steps — but its backward 0.25 stride had never run
     * anywhere except the list top, where this loop returns at step 1, or the chain's detail screen.
     * So a caller with a long return trip passes the stride its own screen proves, and an ineffective
     * gesture degrades into one page-sized semantic step instead of a false "stationary" verdict.
     *
     * D-355: a step's movement is sampled by [awaitFingerprintChange], not by an instantaneous
     * re-read. `settle()`'s stability test is satisfied by two identical stale reads, so the D-217
     * comparison (`current` vs an immediately re-read `after`) was never a movement proof — it was a
     * "the tree did not change twice" test, which the shard-2 trace satisfied on all eight steps
     * while the viewport climbed ~11 rows per step and stopped 12 rows short of the title bar. The
     * per-step line's `afterGesture=`/`semantic=` size the two channels.
     */
    fun seekBackToTop(
        marker: String = "最近批量结果",
        maxSteps: Int = 40,
        stride: Float = 0.25f,
    ) {
        var steps = 0
        // D-217 walk diagnostics (revert before PR if not wanted)
        var exitedStationary = false
        var stationaryCount = 0
        while (steps++ < maxSteps) {
            if (has(marker, prefix = true)) {
                // D-217 walk diagnostics (revert before PR if not wanted)
                Log.i("ULScaleWalk", "seekReturn marker=${has(marker, prefix = true)} steps=$steps stationary=$exitedStationary")
                return
            }
            val current = visibleTextFingerprint()
            // D-217 walk diagnostics (revert before PR if not wanted)
            if (steps % 10 == 0) Log.i("ULScaleWalk", "seek step=$steps texts=${current.take(80)}")
            scroll(forward = false, fraction = stride)
            // D-355: movement is sampled with a bounded wait, not an instantaneous re-read — the tree
            // is one frame stale right after scroll(), so `current == after` held on every step of
            // the failing trip while the viewport really moved.
            val gestureMoved = awaitFingerprintChange(current)
            var semanticMoved = false
            if (!gestureMoved && scrollByAccessibilityAction(forward = false)) {
                semanticMoved = awaitFingerprintChange(current)
            }
            val moved = gestureMoved || semanticMoved
            val after = visibleTextFingerprint()
            // D-354/D-355: one bounded trace line per step — the shard-2 failure left eight samples
            // with no reading of any of them, and `afterGesture=` now sizes the two channels.
            Log.i(
                "ULScaleWalk",
                "seekReturn step=$steps moved=$moved afterGesture=$gestureMoved semantic=$semanticMoved stride=$stride " +
                    "before=${current.take(SEEK_TRACE_CHARS)} after=${after.take(SEEK_TRACE_CHARS)}",
            )
            if (current.isNotEmpty() && !moved) {
                stationaryCount++
                runCatching { resetAutomationCache() }
                // Stationary viewport: one final bounded wait for the marker
                // (each has() carries findNode's rate-limited miss reset).
                // D-217 round 21 (closure review): sleep between proofs so
                // consecutive has() reads sample the tree over time instead
                // of back-to-back.
                var proofs = 0
                while (!has(marker, prefix = true) && proofs++ < 3) {
                    SystemClock.sleep(150)
                }
                if (has(marker, prefix = true)) {
                    // D-217 walk diagnostics (revert before PR if not wanted)
                    Log.i("ULScaleWalk", "seekReturn marker=${has(marker, prefix = true)} steps=$steps stationary=$exitedStationary")
                    return
                }
                if (stationaryCount >= 8) {
                    // D-217 walk diagnostics (revert before PR if not wanted)
                    exitedStationary = true
                    Log.i("ULScaleWalk", "seekReturn marker=${has(marker, prefix = true)} steps=$steps stationary=$exitedStationary")
                    return
                }
            } else {
                stationaryCount = 0
            }
        }
        // D-217 walk diagnostics (revert before PR if not wanted)
        Log.i("ULScaleWalk", "seekReturn marker=${has(marker, prefix = true)} steps=$steps stationary=$exitedStationary")
    }

    /**
     * D-354: one scroll driven by the container's own accessibility action — the channel D-344 proved
     * on this screen when gesture injection was refused after a force-stop relaunch.
     * [seekBackToTop] calls it when [awaitFingerprintChange] shows the backward gesture changed
     * nothing, so a still-standing gesture becomes one page-sized semantic step instead of a false
     * "stationary" verdict. A performed action counts in [scrollActionFallbacks] exactly like
     * [scroll]'s refusal fallback. Forward is D-344-proven; backward is the same platform action and is
     * expected to page, but it is unproven on this list — the caller's per-step line records
     * `semantic=` and `moved=` either way, so the next device run answers it instead of us.
     */
    private fun scrollByAccessibilityAction(forward: Boolean): Boolean {
        tick()
        val action =
            if (forward) {
                AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            } else {
                AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            }
        val performed = scrollable().performAction(action)
        if (performed) {
            scrollActionFallbacks++
            settle()
        }
        return performed
    }

    /** D-354: the return trip's movement sample — visible texts only, the shape D-217 shipped. */
    private fun visibleTextFingerprint(): String = nodes(root()).filter { it.isVisibleToUser }.joinToString("|") { it.text?.toString().orEmpty() }

    /**
     * D-355: waits (bounded) until the visible tree differs from [before], and reports whether it did.
     *
     * The instantaneous re-read this replaces is why the shard-2 return trip lied: [scroll] ends with
     * [settle], and settle's stability test is satisfied by two identical STALE reads, so
     * `before == after` on every step while the viewport really climbed ~11 rows per step — the
     * failing trace's `before=` column walks 100.94 → 100.83 → 100.62 → 100.51 … and the trip stopped
     * 12 rows short of the title bar. The poll forces the client cache to refresh between reads (the
     * same reset the stationary branch performs, which is exactly what made the NEXT step's sample
     * fresh in that run): a real move is then seen within [SEEK_MOVE_TIMEOUT_MS] — ~5 lag samples of
     * [SEEK_MOVE_POLL_MS], the D-217 round-15 lag — and a genuinely still viewport pays that budget
     * once per channel instead of being declared stationary on a stale frame.
     */
    private fun awaitFingerprintChange(before: String): Boolean {
        val deadline = SystemClock.elapsedRealtime() + SEEK_MOVE_TIMEOUT_MS
        while (SystemClock.elapsedRealtime() < deadline) {
            runCatching { resetAutomationCache() }
            SystemClock.sleep(SEEK_MOVE_POLL_MS)
            if (visibleTextFingerprint() != before) return true
        }
        return false
    }

    fun traverse(expected: List<ScaleRow>): Int {
        check(expected.isNotEmpty())
        edge(last = false)
        var observed = 0
        var previousStart = 0
        var previous = emptyList<String>()
        val signatures = expected.map { it.signature }
        var retries = 0
        while (observed < expected.size) {
            tick()
            val window = candidateNodes().map(::signature)
            if (window.isEmpty()) {
                check(observed == 0)
                scroll(fraction = 0.3f)
                continue
            }
            val start = scaleWindowOffset(signatures, window, previousStart, observed)
            if (start == null || (window == previous && observed > 0)) {
                check(++retries <= 4) { "ambiguous, skipped or stationary candidate window" }
                scroll(forward = false, fraction = 0.2f)
                scroll(fraction = 0.3f)
                continue
            }
            check(start + window.size > observed) { "candidate traversal made no progress" }
            observed = start + window.size
            previousStart = start
            previous = window
            retries = 0
            if (observed < expected.size) scroll()
        }
        check(previous.last() == signatures.last())
        return observed
    }
}
