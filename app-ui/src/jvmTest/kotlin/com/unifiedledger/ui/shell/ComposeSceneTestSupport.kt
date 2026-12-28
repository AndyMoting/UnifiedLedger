package com.unifiedledger.ui.shell

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import kotlin.test.assertNotNull

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
internal fun settle(scene: ImageComposeScene) {
    repeat(6) { scene.render() }
}

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
internal fun ImageComposeScene.allNodes(): List<SemanticsNode> {
    val owners = semanticsOwners
    return owners.flatMap { owner -> owner.unmergedRootSemanticsNode.allNodes() }
}

internal fun SemanticsNode.allNodes(): List<SemanticsNode> = listOf(this) + children.flatMap { child -> child.allNodes() }

internal fun SemanticsNode.exactTexts(): List<String> =
    if (config.contains(SemanticsProperties.Text)) {
        config[SemanticsProperties.Text].map { text -> text.text }
    } else {
        emptyList()
    }

internal fun SemanticsNode.descriptions(): List<String> =
    if (config.contains(SemanticsProperties.ContentDescription)) {
        config[SemanticsProperties.ContentDescription]
    } else {
        emptyList()
    }

internal fun SemanticsNode.containsLabel(label: String): Boolean =
    exactTexts().any { text -> text == label || text.contains(label) } ||
        descriptions().any { text -> text == label || text.contains(label) } ||
        children.any { child -> child.containsLabel(label) }

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
internal fun ImageComposeScene.clickableNodes(predicate: (SemanticsNode) -> Boolean): List<SemanticsNode> =
    allNodes().filter { candidate ->
        candidate.config.contains(SemanticsActions.OnClick) && predicate(candidate)
    }

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
internal fun ImageComposeScene.clickNode(predicate: (SemanticsNode) -> Boolean): SemanticsNode {
    val node =
        clickableNodes(predicate).minByOrNull { candidate -> candidate.boundsInRoot.width * candidate.boundsInRoot.height }
    assertNotNull(node, "clickable node not found")
    val click = node.config[SemanticsActions.OnClick].action
    assertNotNull(click)
    click.invoke()
    return node
}

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
internal fun ImageComposeScene.clickText(label: String) {
    clickNode { node -> node.containsLabel(label) }
}

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
internal fun ImageComposeScene.clickDescription(description: String) {
    clickNode { node -> node.containsLabel(description) }
}

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
internal fun ImageComposeScene.findText(text: String): SemanticsNode? =
    allNodes()
        .filter { node -> node.exactTexts().contains(text) }
        .minByOrNull { node -> node.boundsInRoot.width * node.boundsInRoot.height }

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
internal fun ImageComposeScene.findDescription(description: String): SemanticsNode? =
    allNodes()
        .filter { node -> node.descriptions().contains(description) }
        .minByOrNull { node -> node.boundsInRoot.width * node.boundsInRoot.height }

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
internal fun ImageComposeScene.findTextContaining(text: String): SemanticsNode? =
    allNodes()
        .filter { node -> node.exactTexts().any { value -> value.contains(text) } }
        .minByOrNull { node -> node.boundsInRoot.width * node.boundsInRoot.height }

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
internal fun ImageComposeScene.swipe(
    from: Offset,
    to: Offset,
    steps: Int = 6,
    startMillis: Long = 100L,
) {
    sendPointerEvent(
        eventType = PointerEventType.Press,
        position = from,
        timeMillis = startMillis,
        type = PointerType.Touch,
        button = PointerButton.Primary,
    )
    for (step in 1..steps) {
        val fraction = step.toFloat() / steps.toFloat()
        sendPointerEvent(
            eventType = PointerEventType.Move,
            position = Offset(from.x + (to.x - from.x) * fraction, from.y + (to.y - from.y) * fraction),
            timeMillis = startMillis + step * 16L,
            type = PointerType.Touch,
        )
        render()
    }
    sendPointerEvent(
        eventType = PointerEventType.Release,
        position = to,
        timeMillis = startMillis + (steps + 1) * 16L,
        type = PointerType.Touch,
        button = PointerButton.Primary,
    )
    render()
}
