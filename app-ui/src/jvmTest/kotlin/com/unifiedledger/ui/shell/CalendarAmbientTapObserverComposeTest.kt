package com.unifiedledger.ui.shell

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.scene.ComposeScenePointer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * B10-T15 (B10-15-02): the ambient tap observer records only COMPLETED taps at the Final pass,
 * never consumes input, never turns a drag into a ripple and never blocks clickable selection or
 * scrolling. It is intentionally purely observational: one tap = one child click + one ripple,
 * zero extra detail fetches.
 */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class CalendarAmbientTapObserverComposeTest {
    @Test
    fun completedTapClicksTheDayOnceAndStartsExactlyOneBackgroundRipple() {
        var clicks = 0
        val ripples = mutableListOf<Offset>()
        val scene = createScene(active = true, onClick = { clicks++ }, onRipple = { ripples += it })
        try {
            scene.render()
            scene.pointerTap(Offset(150f, 150f))
            assertEquals(1, clicks, "the child selection must run exactly once")
            assertEquals(1, ripples.size, "one completed tap records one ripple")
            assertTrue(ripples.single().x in 140f..160f && ripples.single().y in 140f..160f)
        } finally {
            scene.close()
        }
    }

    @Test
    fun draggedSwipeIsNotRecordedAsARippleAndTheObserverNeverConsumesIt() {
        var drags = 0
        val ripples = mutableListOf<Offset>()
        val scene = createDragScene(active = true, onDrag = { drags++ }, onRipple = { ripples += it })
        try {
            scene.render()
            scene.pointerPress(Offset(150f, 150f), timeMillis = 100L)
            scene.pointerMove(Offset(150f, 230f), timeMillis = 110L)
            scene.render()
            scene.pointerMove(Offset(150f, 260f), timeMillis = 120L)
            scene.render()
            scene.pointerRelease(Offset(150f, 260f), timeMillis = 130L)
            scene.render()
            assertTrue(drags > 0, "the child gesture handler must still receive the drag")
            assertEquals(0, ripples.size, "a cancelled/dragged gesture must never record a ripple")
        } finally {
            scene.close()
        }
    }

    @Test
    fun inactiveObserverRecordsNoRippleWhileSelectionStillWorks() {
        var clicks = 0
        val ripples = mutableListOf<Offset>()
        val scene = createScene(active = false, onClick = { clicks++ }, onRipple = { ripples += it })
        try {
            scene.render()
            scene.pointerTap(Offset(150f, 150f))
            assertEquals(1, clicks)
            assertEquals(0, ripples.size, "OFF/reduced-motion/background observations do nothing")
        } finally {
            scene.close()
        }
    }

    @Test
    fun releaseMovedPastTouchSlopWithoutMoveEventsIsNotARipple() {
        var clicks = 0
        val ripples = mutableListOf<Offset>()
        val scene = createScene(active = true, onClick = { clicks++ }, onRipple = { ripples += it })
        try {
            scene.render()
            scene.pointerPress(Offset(150f, 150f), timeMillis = 100L)
            scene.render()
            // Release 90px away (> touch slop ~18px) with no intermediate Move event.
            scene.pointerRelease(Offset(150f, 240f), timeMillis = 110L)
            scene.render()
            assertEquals(0, ripples.size, "release-position displacement must be included in the touch-slop check")
        } finally {
            scene.close()
        }
    }

    @Test
    fun multiTouchWithHeldFingerAndSecondTapReleaseRecordsZeroRipples() {
        val ripples = mutableListOf<Offset>()
        val scene = createScene(active = true, onClick = {}, onRipple = { ripples += it })
        val fingerA = PointerId(1)
        val fingerB = PointerId(2)
        try {
            scene.render()
            scene.sendPointers(
                eventType = PointerEventType.Press,
                timeMillis = 100L,
                pointers = listOf(ComposeScenePointer(fingerA, Offset(100f, 100f), pressed = true, type = PointerType.Touch)),
            )
            scene.sendPointers(
                eventType = PointerEventType.Press,
                timeMillis = 110L,
                pointers =
                    listOf(
                        ComposeScenePointer(fingerA, Offset(100f, 100f), pressed = true, type = PointerType.Touch),
                        ComposeScenePointer(fingerB, Offset(200f, 160f), pressed = true, type = PointerType.Touch),
                    ),
            )
            scene.sendPointers(
                eventType = PointerEventType.Release,
                timeMillis = 120L,
                pointers =
                    listOf(
                        ComposeScenePointer(fingerA, Offset(100f, 100f), pressed = true, type = PointerType.Touch),
                        ComposeScenePointer(fingerB, Offset(200f, 160f), pressed = false, type = PointerType.Touch),
                    ),
            )
            scene.render()
            assertEquals(0, ripples.size, "releasing finger B while finger A is held must never start a ripple")
            scene.sendPointers(
                eventType = PointerEventType.Release,
                timeMillis = 130L,
                pointers = listOf(ComposeScenePointer(fingerA, Offset(100f, 100f), pressed = false, type = PointerType.Touch)),
            )
            scene.render()
            assertEquals(0, ripples.size, "a multi-pointer gesture stays cancelled until a fresh single tap")
            scene.pointerTap(Offset(150f, 150f))
            assertEquals(1, ripples.size, "a fresh completed single-pointer tap still ripples")
        } finally {
            scene.close()
        }
    }

    @Test
    fun observerDoesNotConsumeAScrollableChildGesture() {
        var moves = 0
        val ripples = mutableListOf<Offset>()
        val scene = createDragScene(active = true, onDrag = { moves++ }, onRipple = { ripples += it })
        try {
            scene.render()
            scene.pointerPress(Offset(150f, 220f), timeMillis = 100L)
            scene.pointerMove(Offset(150f, 170f), timeMillis = 110L)
            scene.render()
            scene.pointerMove(Offset(150f, 120f), timeMillis = 120L)
            scene.render()
            scene.pointerRelease(Offset(150f, 120f), timeMillis = 130L)
            scene.render()
            assertTrue(moves > 0, "the scrollable child must keep receiving the drag gestures")
            assertEquals(0, ripples.size, "a scroll gesture never starts the tap ripple")
        } finally {
            scene.close()
        }
    }

    private fun createScene(
        active: Boolean,
        onClick: () -> Unit,
        onRipple: (Offset) -> Unit,
    ): ImageComposeScene =
        ImageComposeScene(
            width = 300,
            height = 300,
            density = Density(1f),
        ) {
            AmbientObservedScene(active = active, onClick = onClick, onRipple = onRipple)
        }

    private fun createDragScene(
        active: Boolean,
        onDrag: () -> Unit,
        onRipple: (Offset) -> Unit,
    ): ImageComposeScene =
        ImageComposeScene(
            width = 300,
            height = 300,
            density = Density(1f),
        ) {
            AmbientDragScene(active = active, onDrag = onDrag, onRipple = onRipple)
        }

    @Composable
    private fun AmbientDragScene(
        active: Boolean,
        onDrag: () -> Unit,
        onRipple: (Offset) -> Unit,
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .calendarAmbientTapObserver(active = active, onCompletedTap = onRipple),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier =
                    Modifier
                        .size(200.dp)
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDrag = { change, _ ->
                                    change.consume()
                                    onDrag()
                                },
                            )
                        },
            )
        }
    }

    @Composable
    private fun AmbientObservedScene(
        active: Boolean,
        onClick: () -> Unit,
        onRipple: (Offset) -> Unit,
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .calendarAmbientTapObserver(active = active, onCompletedTap = onRipple),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier =
                    Modifier
                        .size(200.dp)
                        .clickable(onClick = onClick),
            )
        }
    }

    private fun ImageComposeScene.pointerPress(
        position: Offset,
        timeMillis: Long,
    ) {
        sendPointerEvent(
            eventType = PointerEventType.Press,
            position = position,
            timeMillis = timeMillis,
            button = PointerButton.Primary,
        )
    }

    private fun ImageComposeScene.pointerMove(
        position: Offset,
        timeMillis: Long,
    ) {
        sendPointerEvent(
            eventType = PointerEventType.Move,
            position = position,
            timeMillis = timeMillis,
        )
    }

    private fun ImageComposeScene.pointerRelease(
        position: Offset,
        timeMillis: Long,
    ) {
        sendPointerEvent(
            eventType = PointerEventType.Release,
            position = position,
            timeMillis = timeMillis,
            button = PointerButton.Primary,
        )
    }

    private fun ImageComposeScene.pointerTap(position: Offset) {
        pointerPress(position, timeMillis = 200L)
        pointerRelease(position, timeMillis = 210L)
        render()
    }

    private fun ImageComposeScene.sendPointers(
        eventType: PointerEventType,
        timeMillis: Long,
        pointers: List<ComposeScenePointer>,
    ) {
        sendPointerEvent(
            eventType = eventType,
            pointers = pointers,
            timeMillis = timeMillis,
        )
    }
}
