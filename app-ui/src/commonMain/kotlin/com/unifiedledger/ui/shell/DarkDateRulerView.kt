package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.LocalDate

internal const val DARK_DATE_RULER_PREVIOUS_DAY_LABEL: String = "上一日"
internal const val DARK_DATE_RULER_NEXT_DAY_LABEL: String = "下一日"
internal const val DARK_DATE_RULER_CONFIRM_LABEL: String = "确认"
internal const val DARK_DATE_RULER_TODAY_LABEL: String = "今天"
internal const val DARK_DATE_RULER_VISIBLE_OFFSETS: Int = 3

internal fun darkDateRulerPreviewLabel(date: LocalDate): String = "${date.monthNumber}月${date.dayOfMonth}日"

/**
 * Borderless horizontal date ruler with a fixed center pointer. Horizontal drags snap the center
 * preview/sun only; a tap or the accessibility 确认 action commits the current preview date once.
 * Vertical drags are left to the surrounding list, and no read is issued while the preview moves.
 */
@Composable
internal fun DarkDateRuler(
    state: DarkDateRulerState,
    onPreviewDate: (LocalDate) -> Unit,
    onCommitPreview: () -> Unit,
    onCommitDate: (LocalDate) -> Unit,
    onCancelDrag: () -> Unit,
    onReturnToToday: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val latestState = rememberUpdatedState(state)
    val latestOnPreviewDate = rememberUpdatedState(onPreviewDate)
    val latestOnCommitPreview = rememberUpdatedState(onCommitPreview)
    val latestOnCommitDate = rememberUpdatedState(onCommitDate)
    val latestOnCancelDrag = rememberUpdatedState(onCancelDrag)
    val a11yState = rememberUpdatedState(state)
    val accessibilityActions =
        listOf(
            CustomAccessibilityAction(DARK_DATE_RULER_PREVIOUS_DAY_LABEL) {
                val next = a11yState.value.accessibilityPreviousDay()
                latestOnPreviewDate.value(next.previewDate)
                true
            },
            CustomAccessibilityAction(DARK_DATE_RULER_NEXT_DAY_LABEL) {
                val next = a11yState.value.accessibilityNextDay()
                latestOnPreviewDate.value(next.previewDate)
                true
            },
            CustomAccessibilityAction(DARK_DATE_RULER_CONFIRM_LABEL) {
                latestOnCommitPreview.value()
                true
            },
        )
    val previewLabel = darkDateRulerPreviewLabel(state.previewDate)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = previewLabel,
                color = colors.ink,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            if (state.previewIsToday) {
                Text(
                    text = "今天",
                    color = colors.accentText,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(end = 6.dp),
                )
            }
            Box(
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(colors.surface2)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = DARK_DATE_RULER_TODAY_LABEL,
                            onClick = onReturnToToday,
                        ).padding(horizontal = 12.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = DARK_DATE_RULER_TODAY_LABEL,
                    color = colors.ink,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surface2.copy(alpha = 0.55f))
                    .semantics {
                        contentDescription = "日期尺，预览 $previewLabel"
                        customActions = accessibilityActions
                    }.pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val touchSlop = viewConfiguration.touchSlop
                            val startDate = latestState.value.previewDate
                            var totalDx = 0f
                            var totalDy = 0f
                            var axis: DarkSwipeAxis? = null
                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id }
                                    if (change == null) {
                                        // The tracked pointer vanished: treat it as a system cancel.
                                        latestOnCancelDrag.value()
                                        break
                                    }
                                    if (!change.pressed) {
                                        // Compose 1.12 has no PointerEventType.Cancel: a system cancel
                                        // arrives either as a non-Release terminal event or as a
                                        // platform cancel signal; both must revert the preview instead of
                                        // committing it.
                                        if (event.type != PointerEventType.Release || event.isPlatformCancelEvent()) {
                                            latestOnCancelDrag.value()
                                            break
                                        }
                                        when (darkDateRulerReleaseOutcome(axis, change.isConsumed)) {
                                            DarkDateRulerReleaseOutcome.COMMIT_PREVIEW -> {
                                                val tapped =
                                                    darkDateRulerTapTarget(
                                                        state = latestState.value,
                                                        positionXPx = down.position.x,
                                                        rulerWidthPx = size.width.toFloat(),
                                                    )
                                                if (tapped != null) latestOnCommitDate.value(tapped)
                                            }
                                            DarkDateRulerReleaseOutcome.CANCEL_DRAG -> latestOnCancelDrag.value()
                                            DarkDateRulerReleaseOutcome.FINISH_DRAG -> Unit
                                        }
                                        break
                                    }
                                    val delta = change.positionChange()
                                    totalDx += delta.x
                                    totalDy += delta.y
                                    if (axis == null) {
                                        axis = darkSwipeLockAxis(totalDx, totalDy, touchSlop)
                                    }
                                    when (axis) {
                                        DarkSwipeAxis.Horizontal -> {
                                            change.consume()
                                            val measuredDayWidthPx = darkDateRulerDayWidthPx(size.width.toFloat())
                                            val shift = darkDateRulerDragDayShift(totalDx, measuredDayWidthPx)
                                            val next = latestState.value.dragToFrom(startDate, shift)
                                            if (next.previewDate != latestState.value.previewDate) {
                                                latestOnPreviewDate.value(next.previewDate)
                                            }
                                        }
                                        DarkSwipeAxis.Vertical -> break
                                        null -> Unit
                                    }
                                }
                            } catch (cancelled: CancellationException) {
                                latestOnCancelDrag.value()
                                throw cancelled
                            }
                        }
                    },
            contentAlignment = Alignment.Center,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (offset in -DARK_DATE_RULER_VISIBLE_OFFSETS..DARK_DATE_RULER_VISIBLE_OFFSETS) {
                    val date = darkStepDate(state.previewDate, offset)
                    val inBounds = date >= state.bounds.start && date <= state.bounds.endInclusive
                    val center = offset == 0
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        if (!inBounds) {
                            Spacer(Modifier.height(32.dp))
                        } else {
                            Text(
                                text = if (date.dayOfMonth == 1) "${date.monthNumber}月" else date.dayOfMonth.toString(),
                                color =
                                    if (center) {
                                        colors.accentText
                                    } else if (date == state.today) {
                                        colors.ink
                                    } else {
                                        colors.muted
                                    },
                                fontSize = if (center) 15.sp else 12.sp,
                                fontWeight = if (center) FontWeight.SemiBold else FontWeight.Normal,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text =
                                    if (date == state.today) {
                                        "今"
                                    } else if (offset == 0) {
                                        "◆"
                                    } else {
                                        " "
                                    },
                                color = if (center) colors.accentText else colors.faint,
                                fontSize = if (date == state.today) 9.sp else 8.sp,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            Box(
                modifier =
                    Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 2.dp)
                        .width(2.dp)
                        .height(8.dp)
                        .clip(CircleShape)
                        .background(colors.accentText),
            )
        }
    }
}
