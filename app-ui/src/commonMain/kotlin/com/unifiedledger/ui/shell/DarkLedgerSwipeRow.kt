package com.unifiedledger.ui.shell

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.theme.DarkLedgerTheme

private val DARK_SWIPE_ACTION_BUTTON_WIDTH: Dp = 76.dp

internal val DARK_SWIPE_REVEAL_WIDTH: Dp = DARK_SWIPE_ACTION_BUTTON_WIDTH * 2

/** Rounded container shape per row edge: only the first/last (or single) row owns corner radii. */
internal fun darkFlowRowShape(
    edge: DarkLedgerFlowCardEdge,
    radius: Dp,
): RoundedCornerShape =
    when (edge) {
        DarkLedgerFlowCardEdge.SINGLE -> RoundedCornerShape(radius)
        DarkLedgerFlowCardEdge.FIRST -> RoundedCornerShape(topStart = radius, topEnd = radius, bottomEnd = 0.dp, bottomStart = 0.dp)
        DarkLedgerFlowCardEdge.MIDDLE -> RoundedCornerShape(0.dp)
        DarkLedgerFlowCardEdge.LAST -> RoundedCornerShape(topStart = 0.dp, topEnd = 0.dp, bottomEnd = radius, bottomStart = radius)
    }

/**
 * Wraps one opaque ledger row with a left-swipe reveal of 「改分类」 and 「作废」. Vertical drags
 * belong to the list, only one row is open at a time, and a full swipe never auto-triggers void.
 * The same actions are exposed as custom accessibility actions for keyboard and screen readers.
 */
@Composable
internal fun DarkLedgerSwipeRow(
    item: DarkLedgerEntryItem,
    openRowId: String?,
    onOpenRowChange: (String?) -> Unit,
    onRecategorize: (TransactionId) -> Unit,
    onVoid: (TransactionId) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    edge: DarkLedgerFlowCardEdge = DarkLedgerFlowCardEdge.SINGLE,
) {
    val colors = DarkLedgerTheme.colors
    val style = DarkLedgerTheme.style
    val masked = LocalAmountMask.current
    val rowId = item.transactionId.value
    val isOpen = openRowId == rowId
    val density = LocalDensity.current
    val revealWidthPx = with(density) { DARK_SWIPE_REVEAL_WIDTH.toPx() }
    val settledOffset by
        animateDpAsState(
            targetValue = if (isOpen) -DARK_SWIPE_REVEAL_WIDTH else 0.dp,
            label = "swipeRowOffset",
        )
    var dragging by remember(rowId) { mutableStateOf(false) }
    var dragOffsetPx by remember(rowId) { mutableStateOf(0f) }
    val latestOpenRowId = rememberUpdatedState(openRowId)
    val latestOnOpenRowChange = rememberUpdatedState(onOpenRowChange)
    val latestRecategorize = rememberUpdatedState(onRecategorize)
    val latestVoid = rememberUpdatedState(onVoid)
    val shape = darkFlowRowShape(edge, style.cardCornerRadius)
    val dragOffset = with(density) { dragOffsetPx.toDp() }
    val rowOffset = if (dragging) dragOffset else settledOffset
    val recategorizeLabel =
        darkLedgerRowActionLabel(DarkLedgerRowAction.Recategorize(item.transactionId), masked)
    val voidLabel =
        darkLedgerRowActionLabel(DarkLedgerRowAction.Void(item.transactionId), masked)
    val collapseRow: () -> Unit = {
        latestOnOpenRowChange.value(null)
    }
    val actionDescriptions = remember(recategorizeLabel, voidLabel) { listOf(recategorizeLabel, voidLabel) }
    val accessibilityActions =
        remember(item.transactionId, actionDescriptions) {
            listOf(
                CustomAccessibilityAction(actionDescriptions[0]) {
                    latestRecategorize.value(item.transactionId)
                    true
                },
                CustomAccessibilityAction(actionDescriptions[1]) {
                    latestVoid.value(item.transactionId)
                    true
                },
            )
        }
    val onRowClick: () -> Unit = {
        if (latestOpenRowId.value == rowId) {
            collapseRow()
        } else {
            onClick()
        }
    }
    val voidActionBackground = colors.signalSoft.compositeOver(colors.surface2)
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(shape)
                .semantics { customActions = accessibilityActions },
    ) {
        // Opaque action plates sit behind the row on the trailing edge; no glass inside list rows.
        Row(
            modifier =
                Modifier
                    .matchParentSize()
                    .background(colors.surface2),
            horizontalArrangement = Arrangement.End,
        ) {
            DarkLedgerSwipeActionButton(
                label = recategorizeLabel,
                background = colors.surface3,
                contentColor = colors.ink,
                onClick = {
                    collapseRow()
                    latestRecategorize.value(item.transactionId)
                },
            )
            DarkLedgerSwipeActionButton(
                label = voidLabel,
                background = voidActionBackground,
                contentColor = colors.signalText,
                onClick = {
                    collapseRow()
                    latestVoid.value(item.transactionId)
                },
            )
        }
        Box(
            modifier =
                Modifier
                    .offset(x = rowOffset)
                    .fillMaxWidth()
                    .pointerInput(rowId, revealWidthPx) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            if (latestOpenRowId.value != null && latestOpenRowId.value != rowId) {
                                latestOnOpenRowChange.value(null)
                            }
                            val touchSlop = viewConfiguration.touchSlop
                            val startedOpen = latestOpenRowId.value == rowId
                            val startOffset = if (startedOpen) -revealWidthPx else 0f
                            var totalDx = 0f
                            var totalDy = 0f
                            var axis: DarkSwipeAxis? = null
                            val pointerId = down.id
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                                if (!change.pressed) break
                                val delta = change.positionChange()
                                totalDx += delta.x
                                totalDy += delta.y
                                if (axis == null) {
                                    axis = darkSwipeLockAxis(totalDx, totalDy, touchSlop)
                                    if (axis == DarkSwipeAxis.Horizontal) {
                                        dragging = true
                                    }
                                }
                                when (axis) {
                                    DarkSwipeAxis.Horizontal -> {
                                        change.consume()
                                        dragOffsetPx =
                                            darkSwipeRevealOffset(startOffset + totalDx, revealWidthPx)
                                    }
                                    DarkSwipeAxis.Vertical -> {
                                        if (darkSwipeVerticalScrollCollapses(axis)) {
                                            latestOnOpenRowChange.value(null)
                                        }
                                        break
                                    }
                                    null -> Unit
                                }
                            }
                            if (axis == DarkSwipeAxis.Horizontal) {
                                dragging = false
                                latestOnOpenRowChange.value(
                                    darkSwipeSettleOpenRow(
                                        rowId = rowId,
                                        offsetPx = dragOffsetPx,
                                        revealWidthPx = revealWidthPx,
                                    ),
                                )
                                dragOffsetPx = 0f
                            } else {
                                dragging = false
                            }
                        }
                    },
        ) {
            DarkLedgerEntryRow(
                item = item,
                onClick = onRowClick,
                edge = edge,
            )
        }
    }
}

@Composable
private fun DarkLedgerSwipeActionButton(
    label: String,
    background: Color,
    contentColor: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier =
            Modifier
                .width(DARK_SWIPE_ACTION_BUTTON_WIDTH)
                .fillMaxHeight()
                .background(background)
                .clickable(
                    role = Role.Button,
                    onClickLabel = label,
                    onClick = onClick,
                ).padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = contentColor,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}
