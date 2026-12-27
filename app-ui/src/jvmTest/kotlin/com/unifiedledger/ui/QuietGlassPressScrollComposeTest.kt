package com.unifiedledger.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.shell.QuietGlassButtonMotion
import com.unifiedledger.ui.shell.quietGlassPressScrollGuard
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/**
 * B05-T07: scroll-cancelled pointer drags never click, while keyboard and accessibility
 * activation stay completely independent of pointer cancellation - even mid-drag.
 */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class QuietGlassPressScrollComposeTest {
    @Test
    fun scrollCancelledPointerDragNeverClicksAndAFreshTapStillClicks() {
        var clicks = 0
        val focusRequester = FocusRequester()
        val scene = createScene(focusRequester) { clicks++ }
        try {
            scene.render()
            scene.pointerDrag(Offset(150f, 150f), Offset(150f, 230f))
            assertEquals(0, clicks, "a scroll-cancelled pointer drag must never invoke onClick")

            scene.pointerTap(Offset(150f, 150f))
            assertEquals(1, clicks, "a fresh tap after cancellation must still invoke onClick")
        } finally {
            scene.close()
        }
    }

    @Test
    fun accessibilityClickWorksMidDragAndDoesNotLetTheCancelledReleaseClick() {
        var clicks = 0
        val focusRequester = FocusRequester()
        val scene = createScene(focusRequester) { clicks++ }
        try {
            scene.render()
            scene.pointerPress(Offset(150f, 150f), 100L)
            scene.pointerMove(Offset(150f, 230f), 110L)
            scene.render()

            clickViaAccessibility(scene)
            assertEquals(1, clicks, "an accessibility click mid-drag must always activate")

            scene.pointerRelease(Offset(150f, 230f), 120L)
            scene.render()
            assertEquals(1, clicks, "the cancelled pointer release must not add a second click")

            clickViaAccessibility(scene)
            assertEquals(2, clicks, "accessibility activation stays independent after the gesture")
        } finally {
            scene.close()
        }
    }

    @Test
    fun keyboardClickWorksMidDragAndDoesNotLetTheCancelledReleaseClick() {
        var clicks = 0
        val focusRequester = FocusRequester()
        val scene = createScene(focusRequester) { clicks++ }
        try {
            scene.render()
            focusRequester.requestFocus()
            scene.render()

            scene.pointerPress(Offset(150f, 150f), 100L)
            scene.pointerMove(Offset(150f, 230f), 110L)
            scene.render()

            pressEnter(scene)
            assertEquals(1, clicks, "a keyboard activation mid-drag must always activate")

            scene.pointerRelease(Offset(150f, 230f), 120L)
            scene.render()
            assertEquals(1, clicks, "the cancelled pointer release must not add a second click")

            pressEnter(scene)
            assertEquals(2, clicks, "keyboard activation stays independent after the gesture")
        } finally {
            scene.close()
        }
    }

    private fun createScene(
        focusRequester: FocusRequester,
        onClick: () -> Unit,
    ): ImageComposeScene =
        ImageComposeScene(
            width = 300,
            height = 300,
            density = Density(1f),
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                GuardedClickableTarget(focusRequester = focusRequester, onClick = onClick)
            }
        }

    @Composable
    private fun GuardedClickableTarget(
        focusRequester: FocusRequester,
        onClick: () -> Unit,
    ) {
        val motion = remember { QuietGlassButtonMotion() }
        Box(
            modifier =
                Modifier
                    .size(200.dp)
                    .quietGlassPressScrollGuard(motion = motion, reducedMotion = true),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .semantics { contentDescription = TARGET_DESCRIPTION }
                        .focusRequester(focusRequester)
                        .clickable(role = Role.Button, onClick = onClick),
                contentAlignment = Alignment.Center,
            ) {}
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

    private fun ImageComposeScene.pointerDrag(
        from: Offset,
        to: Offset,
    ) {
        pointerPress(from, timeMillis = 100L)
        pointerMove(to, timeMillis = 110L)
        render()
        pointerRelease(to, timeMillis = 120L)
        render()
    }

    private fun ImageComposeScene.pointerTap(position: Offset) {
        pointerPress(position, timeMillis = 200L)
        pointerRelease(position, timeMillis = 210L)
        render()
    }

    private fun clickViaAccessibility(scene: ImageComposeScene) {
        val owner = scene.semanticsOwners.firstOrNull()
        assertNotNull(owner, "the scene must expose a semantics owner")
        val node = owner.rootSemanticsNode.findTarget()
        assertNotNull(node, "the guarded clickable target must expose semantics")
        val action = assertNotNull(node.config[SemanticsActions.OnClick].action, "the target must expose an accessibility click action")
        action.invoke()
    }

    private fun pressEnter(scene: ImageComposeScene) {
        scene.sendKeyEvent(KeyEvent(key = Key.Enter, type = KeyEventType.KeyDown))
        scene.sendKeyEvent(KeyEvent(key = Key.Enter, type = KeyEventType.KeyUp))
        scene.render()
    }

    private fun SemanticsNode.findTarget(): SemanticsNode? {
        val config = config
        if (
            config.contains(SemanticsProperties.ContentDescription) &&
            config[SemanticsProperties.ContentDescription].any { it == TARGET_DESCRIPTION }
        ) {
            return this
        }
        for (child in children) {
            child.findTarget()?.let { return it }
        }
        return null
    }

    private companion object {
        const val TARGET_DESCRIPTION = "guarded-click-target"
    }
}
